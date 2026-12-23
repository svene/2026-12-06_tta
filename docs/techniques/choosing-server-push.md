# Choosing how the server pushes to the browser

This is a guide, not a Technique. It compares the ways a TTA system can tell an open page that something changed when the page did not ask, and when each way fits. Which one fits depends on what the push carries, how often it comes, which UI approach the project uses ([Choosing a UI approach](choosing-a-ui.md)), and what runs between the browser and the system. The Technique [Server push](server-push/README.md) makes the choice for TTA: signals, never content ([ADR 0009](../adr/0009-signals-not-content.md)), delivered by nothing, by polling or by SSE. This page keeps the comparison and the evidence behind its rules, including the ways the Technique leaves out.

## What it is

An [Action](../../GLOSSARY.md#ui) usually answers a [UI event](../../GLOSSARY.md#ui) in its own response, and the components showing the changed data fetch their [Component route](../../GLOSSARY.md#ui) again. This needs nothing more, as long as the change is done when the response leaves. Three cases do not fit:

- **asynchronous completion**: the Action only starts the change (for example, a Kafka message), and the result exists only later;
- **changes made elsewhere**: another user, another system or a scheduled job changes data that an open page shows;
- **progress**: a long-running job reports its steps before it is done.

For these, the server needs a [Push channel](../../GLOSSARY.md#ui): a long-lived connection on which it sends the page messages without a request. Polling is the alternative that needs none.

Every way of doing it answers two questions independently:

1. **What the push carries**:
   - **a signal**: a UI event, on which components fetch again;
   - **content**: rendered HTML;
   - **content**: [Envelopes](../../GLOSSARY.md#ui) that the UI renders.
2. **How it travels**: polling, server-sent events (SSE), a WebSocket, or a streamed `multipart/mixed` response.

### Where TTA stands today

Since 1.2.0, the Scaffolder's projects push **signals over SSE**, with both UIs and with or without Kafka, by the [Server push](server-push/README.md) rules. An EventReceiver observes the core's CDI event and calls `UiEventsSSE.broadcast`, a Vert.x route at `GET /ui-events` that writes the event's name and the record's id. The page opens the channel with hx-sse, the `hx-ui-events` extension fires each message as an event on `document.body`, and the components that list it fetch again ([with Quarkus](server-push/quarkus.md), [with htmx](server-push/htmx.md)). [svene/2026-11-29_tta-scaffolder#29](https://github.com/svene/2026-11-29_tta-scaffolder/issues/29) brought this; before it, only the Kafka projects pushed, with a plain `EventSource`, a bare event name, no heartbeat and no catch-up. Since 1.3.0, a page also retries its first connect ([When the first connect fails](server-push/htmx.md#when-the-first-connect-fails)).

What a generated project does not have:

- **fan-out across replicas**: `OrderReceived` reaches only the pages of the replica that consumed the message (see [Fan-out across replicas](server-push/quarkus.md#fan-out-across-replicas));
- **a login**, so a project that adds one also adds the rules for [Session expiry](#session-expiry).

## What the push carries

### The ordering problem

José Valim ([WebSockets vs. SSE should be about ordering and correctness](https://dashbit.co/blog/websockets-vs-sse), 2026-08-25) argues that the choice of transport matters less than the **ordering** of data that reaches a page over two paths:

- the answers to its own requests;
- the pushed updates.

If a pushed update carries data and overtakes a response, or a response overtakes it, the page can show stale data and nothing will correct it. This can happen with any transport. He lists these remedies:

1. send every update over the one stream;
2. long polling;
3. one WebSocket for requests and updates;
4. push only a **refresh signal**, on which the client fetches again;
5. reorder on the client.

TTA's UI event is remedy 4.

### Signal: a UI event, components fetch again

The push says only "X changed", optionally with an id. The components listening for X fetch their Component route, exactly as they do after an Action.

- **Converges**: every fetch reads the whole current state, so a late or reordered signal costs a superfluous fetch, never a wrong page. Two conditions apply:
  - **The last fetch wins.** The list must end on the answer to the newest event, and an older answer must never be swapped in after a newer one. A list that fetches again on UI events carries `hx-sync="this:queue last"` explicitly. A [prototype](https://github.com/svene/2026-12-06_tta/tree/prototype/hx-sync-burst/prototypes/hx-sync-burst) on htmx 4.0.2 compared the strategies under bursts and a sustained stream of events ([hx-sync under a burst](https://github.com/svene/2026-12-06_tta/issues/23)):
    - Without `hx-sync`, the source uses `queue first`: the running request, plus one waiting; later ones are dropped. The docs say `drop`, which disagrees with the source. A waiting request sends its fetch only when its turn comes, so a fetch that takes no values from the event still ends on the newest state. But htmx collects a request's values when the event fires, so a waiting request that carries values (a field, `hx-vals`) sends the values of an older event.
    - `queue last` keeps only the newest waiting request. It ends on the newest state in both cases and sends about one fetch per fetch duration (22 fetches for 60 events in 5 s). This holds only while the element survives its own swap: the prototype swapped the content. With `outerHTML` the first answer replaces the element, and htmx drops the answer to the waiting request; `outerMorph` keeps the element and ends on the newest state (found in [svene/2026-11-29_tta-scaffolder#35](https://github.com/svene/2026-11-29_tta-scaffolder/issues/35)).
    - `drop` loses an event that arrives while a fetch runs, so the list often ends stale.
    - `replace` aborts the running fetch on each event. Under a stream faster than a fetch it swaps nothing until the stream stops (5 s blank), and the server still runs every query: an abort only closes the connection.
    - `queue all` fetches once per event and works through its backlog long after the events stop (8 s late after 60 events).
    - An aborted fetch that has already read its body still swaps (seen with `replace` and a swap delay); swaps stay in order, so the list still ends on the newest answer.
  - **Catch up after a gap.** Events sent while the channel was down are lost. Every time the channel opens, the first time included, the page fires one UI event, `ChannelOpened`, and every component that fetches again on UI events lists it next to them: `hx-trigger="OrderReceived from:body, ChannelOpened from:body"`. The channel is opened with hx-sse, not a plain `EventSource`. A [prototype](https://github.com/svene/2026-12-06_tta/tree/prototype/sse-catch-up/prototypes/sse-catch-up) on htmx 4.0.2 compared the ways to catch up across a short drop, a 10 s outage, a server restart, a proxy answering `503` during the outage, and an event between the page's first fetch and the channel opening ([Catch-up on reopen](https://github.com/svene/2026-12-06_tta/issues/24)):
    - Without catch-up, the list stays stale in all five.
    - hx-sse fires `htmx:sse:after:connection` on the first connection and on every reconnect, including the one after a hidden tab becomes visible again. One listener turns it into `ChannelOpened` on `document.body`. Listing `htmx:sse:after:connection from:<the channel element>` in each component's trigger works as well, but ties every component to the channel's element.
    - A plain `EventSource` reconnects after a network error, but on an error status (a `503` from a proxy, the Front server's `502` while the system is down) it closes for good. hx-sse retries after an error status too, but only once a stream has been open. The `hx-ui-events` extension retries a page's first connect ([When the first connect fails](server-push/htmx.md#when-the-first-connect-fails)).
    - Replay by `Last-Event-ID` alone fails twice: after a restart the server has lost the events and its ids start again, and an event between the first fetch and the channel opening is never replayed.
    - Catching up on the first opening too costs one extra fetch per component on page load; it closes the gap between the first fetch and the channel opening.
- **Only the component that shows it.** A UI event may carry the id of the changed record in its data, `event: OrderChanged` with `data: {"id":"4711"}`, never in the SSE `id:` field. A small htmx extension on the channel element, `hx-ui-events`, fires each UI event on `document.body` with the parsed data as its `detail`, so a component that shows one record filters on it: `hx-trigger="OrderChanged[detail.id=='4711'] from:body"`. A component that shows many records leaves the filter out. The same extension fires `ChannelOpened` on every opening of the channel. A [prototype](https://github.com/svene/2026-12-06_tta/tree/prototype/sse-event-id/prototypes/sse-event-id) on htmx 4.0.2 and its rewritten hx-sse compared the ways to carry the id ([UI event with an id](https://github.com/svene/2026-12-06_tta/issues/39)):
  - hx-sse fires a named message on the channel element with `detail = {data, id}`, and it bubbles to `body`. Its `id` is the SSE `id:` field, that is the Last-Event-ID: it sticks to every later event that has no `id:` of its own, so an event without an id still matched the last order, and the browser sent that id as `Last-Event-ID` on reconnect.
  - Filtering on the raw data, `JSON.parse(detail.data).id=='4711'`, matches the right component, but throws a page error on every event whose data is not JSON, such as today's bare name.
  - The extension (two hooks, `htmx_sse_before_message` and `htmx_sse_after_connection`) fetched only the matching component, nothing filtered on an event without an id, a list without a filter fetched on every event, and the page logged no error. Data that is not a JSON object gives an empty `detail`.
  - An Action's response can carry the same id in `HX-Trigger: {"OrderChanged": {"id": "4711"}}`, which htmx fires with that object as `detail` (*not confirmed* for htmx 4).
- **Load**: one event makes every listening component on every open page fetch once, all at the same moment. With `hx-sync="this:queue last"`, one component fetches at most once per fetch duration, however many events arrive. So the system reads at most pages × components ÷ fetch duration times a second. A [prototype](https://github.com/svene/2026-12-06_tta/tree/prototype/burst-load/prototypes/burst-load) on htmx 4.0.2 measured 30 open pages with fetches of 150–300 ms ([Load: fetches per burst](https://github.com/svene/2026-12-06_tta/issues/30)):
  - Without a modifier, a burst of 20 events in 0.4 s cost 115 fetches, and a stream of 60 events in 5 s cost 717 (147 a second at its peak). A page shows an event after about 0.3 s.
  - `delay:` is a debounce: each event starts its timer again. It cost 30 fetches for either, but during the stream no page changed until the stream stopped, 5.5 s later. One event alone came 200 ms later.
  - `throttle:T` fetches on the first event, then at most once per T, and always ends on the newest state. `throttle:1s` cost 60 fetches for the burst and 180 for the stream (30 a second), with a lag of at most about 1.3 s.
  - **The rule:** a component carries no modifier by default. Where many viewers meet a busy stream, it adds `throttle:` with an interval chosen for that case, here `hx-trigger="OrderReceived from:body throttle:1s"`. It never uses `delay:` on a UI event. The other remedy, on the server, is to send fewer UI events: at most one per name and id in an interval. It also spares the push channel, and is not decided yet.
- **Security**: the push carries no data beyond an id, so it needs no authorisation per message. Each fetch is authorised as usual. At most, the event name and the id tell a user that something changed, and which record. Where the id alone is sensitive, the server narrows who the event reaches.
- **UI approaches**: it works the same for all of them. Only the Component route the component fetches differs.
- **Latency**: one extra round trip after the event.

### Content: rendered HTML

The push carries the HTML to swap, for example an out-of-band fragment.

- **Ordering**: Valim's problem applies in full. A fragment pushed before a slower fetch answer is overwritten by stale HTML; a fragment that arrives after a newer fetch answer overwrites it. Only a single stream, or versions that the client compares, prevent this.
- **Load**: no extra fetch. The server renders once per message, or once per user when the content differs between users.
- **Security**: each message is data, so it must be rendered for the user of that connection, with the identity the connection opened with. Broadcasting one rendering to everyone is right only when everyone may see it.
- **UI approaches**: this fits a server that renders HTML: a Java template engine, Hono behind, Hono inside the JVM ([Choosing a UI approach](choosing-a-ui.md)). With htmx + Hono the system has no templates, and with Hono in front only the Front server has them, so the system cannot push HTML in either.
- **Latency**: none beyond the push itself.

### Content: Envelopes

The push carries Envelopes, which the UI renders as it does a fetch answer. Both UIs were tried ([#26](https://github.com/svene/2026-12-06_tta/issues/26)).

- **Ordering, load, security**: the same as for HTML.
- **htmx + Hono**: the hono extension renders a pushed Envelope in its hook for `htmx:sse:before:message`. The hook takes an unnamed message whose data is an Envelope, renders it with the Component route's template, and puts the HTML in the message's data; hx-sse then swaps it. A named message stays a UI event, and data that is not JSON passes untouched.
  - **Keep `text/event-stream` in Accept.** hx-sse adds `, text/event-stream` to the Accept header of every request. An extension that sets Accept must keep it, or the SSE connect gets a `406`. The hono extension overwrote it.
- **Hono in front**: the generic pass-through renders. When an answer is `2xx` and `text/event-stream`, it reads the stream message by message, renders the data of each unnamed message that is an Envelope, and writes the HTML as `data:` lines. `id:`, `retry:`, comments and named messages pass unchanged. There is no fourth handler: the pass-through stays generic. If this is adopted, an event stream becomes the one answer it changes, an exception to the rule that it passes answers on unchanged ([Hono in front](hono-in-front/README.md#pass-through)). When the browser leaves, the Front server cancels the upstream stream.
- **A message that fails to render** is skipped, and the stream goes on. htmx + Hono logs it in the console and shows the error banner; the Front server logs it in its own log and sends nothing. Without the catch, an error thrown in the hook escapes hx-sse's read loop (htmx 4.0.2 calls extension hooks without a `try`), so every bad message ends the stream and causes a reconnect.
- **Targets**: one stream per component is the default; its messages swap into the element that opened the stream. A pushed Envelope may name a `target`, an element id. The renderer then wraps the HTML in `<hx-partial hx-target="#<target>" hx-swap="innerHTML">`, so one stream updates several components. htmx 4 swaps partials in an SSE message even when the element that opened the stream has `hx-swap="none"`.
- **Latency**: with a message every 500 ms, a message reached the page in 2 to 11 ms with htmx + Hono and in 2 to 5 ms through the Front server, after a first message of about 140 ms in both (localhost, 8 messages each).

### Scoped to one request

A push does not have to be global. A request can answer with a stream:

- htmx 4's hx-sse takes over any request whose answer is `text/event-stream`;
- hx-multipart takes over any request whose answer is `multipart/mixed`;
- the third-party extension hx-streaming reads a chunked HTML answer that carries the header `HX-Stream-Partials: true`. The answer is the main `<body>` plus `<hx-partial hx-target=… hx-swap=…>` elements, which arrive as they become ready. It also streams a full page load (BigPipe style). It is one-shot, with no reconnect, and it is not part of htmx 4.0.2.

A long-running Action could answer its progress and its result over its own response. That is Valim's remedy 1 for the user's own changes: one stream, in order, with no second channel. It conflicts with the current rule that an Action answers nothing to render ([Action](../../GLOSSARY.md#ui)), so it would need its own decision.

## How it travels

The facts below were checked on 2026-12-11 against:

- htmx 4.0.2;
- Quarkus 3.40.2;
- hono 5.0.1 and @hono/node-server 2.1.11;
- the ingress-nginx docs;
- on 2026-12-12, Traefik 3.8.2, Envoy Gateway 1.10.1, NGINX Gateway Fabric 2.9.2 and F5 NGINX Ingress Controller 5.8.2.

Points marked *not confirmed* are inferred and have not been verified.

| Axis | Polling | SSE | WebSocket | Streamed multipart | Remarks |
|---|---|---|---|---|---|
| Direction | browser asks | server → browser | both ways | server → browser | |
| htmx 4 | ✓ core: `hx-trigger="every 10s"` | ✓ extension `hx-sse` ① | ✓ extension `hx-ws` | ✓ extension `hx-multipart` ① | ① fetch-based, not `EventSource`: any method, any headers |
| Per-message steering | ✗ | ~ `data:` swaps into the element's target; `event: x` fires a DOM event | ~ JSON `{content, target, swap, select}` | ✓ each part has its own `HX-Target`, `HX-Swap`, `HX-Trigger`, …; in htmx 4.0.2 a JSON `HX-Trigger` needs a workaround ([htmx bugs found](../upstream/htmx-bugs.md)) | |
| Quarkus | ✓ any GET | ✓ ② | ✓ websockets-next | ~ hand-written: a helper of about 80 lines writes the boundaries into a `Multi<byte[]>` ([Streamed multipart in Quarkus](#streamed-multipart-in-quarkus)) | ② `Multi<T>` with `@RestStreamElementType`, `Sse.newBroadcaster()`, or a Vert.x route as today |
| Reconnect | — | ✓ ③; `Last-Event-ID` | ~ ③, but only on close codes 1001, 1005, 1006, 1011–1014 | ✓ ③; `HX-Last-Part-ID` | ③ 500 ms, doubling to 60 s, with jitter, unlimited attempts; paused while the tab is hidden |
| Resume after a gap | — | ~ the server must keep and replay events by id; replays are not deduplicated; lost on a restart | ✗ none built in | ~ like SSE, by part id | catch-up by fetching again on every opening works with all of them; TTA's rule for signals ([Catch up after a gap](#signal-a-ui-event-components-fetch-again)) |
| Heartbeat | — | ~ comment lines the server writes; Quarkus has none built in | ~ server ping: `auto-ping-interval`, off by default; no client ping | ~ none defined; an empty part with `HX-Reswap: none`, written by the helper | see [Keep-alive and proxies](#keep-alive-and-proxies) |
| Connections per browser | ✓ none held | ~ ④ | ✓ its own connection (*not confirmed*) | ~ ④ | ④ HTTP/1.1: six per host, shared by all tabs; HTTP/2: about 100 streams on one connection |
| Through the Front server | ✓ | ✓ streams chunk by chunk ⑤ | ✗ a `fetch` pass-through cannot carry an upgrade ⑥ | ✓ ⑤ | ⑤ @hono/node-server pipes the body with backpressure and cancels upstream when the browser leaves; Node's `fetch` gives up after 300 s without a chunk<br>⑥ needs an upgrade handler that pipes sockets, or an Ingress rule that sends the path straight to the system |
| Security | ✓ ⑦ | ~ ⑦, checked once, when the stream opens | ~ identity from the upgrade request, for the whole connection; with OIDC, closed when the token expires; check `Origin` | ~ like SSE | ⑦ an ordinary request; Quarkus does not end an open stream when the session expires, so the server ends it after at most the session timeout ([Session expiry](#session-expiry)) |
| Testing | ✓ plain HTTP | ✓ plain HTTP client reads the stream | ~ needs a WebSocket client | ✓ plain HTTP; test that parts arrive spaced, as the demo does | |
| Standard outside htmx | ✓ | ✓ WHATWG | ✓ RFC 6455 | ~ `multipart/mixed` is standard; the `HX-*` part headers are htmx's | |

✓ an advantage, ~ a cost most projects can live with, ✗ a real cost or an open problem. A circled number points to the remark of the same number in its row.

### Keep-alive and proxies

Every hop between the browser and the system has its own idle limit, and a long-lived stream must send something before the shortest one runs out:

- **Ingress controller**: ingress-nginx is retired (announced 2025-11-11, last release March 2026, repository archived). The Kubernetes project names no single successor, only the Gateway API and a list of controllers; none is a drop-in replacement. Their defaults for a long-lived response differ:
  - **ingress-nginx** (for reference): `proxy-read-timeout` and `proxy-send-timeout` are 60 s between two reads. Proxy buffering is off by default. WebSockets need nothing more than these timeouts.
  - **Traefik** (k3s and k3d ship it; it serves Ingress and the Gateway API): no default timer cuts a silent response (`writeTimeout` and the backend `readTimeout` are 0 s, off). Streaming responses are flushed at once. 250 HTTP/2 streams per connection.
  - **Envoy Gateway**: Envoy's route request timeout of 15 s ends any response that lasts longer, and a heartbeat does not reset it. It must be turned off per route (`HTTPRoute` `timeouts.request: 0s`, or `BackendTrafficPolicy` `requestTimeout`). After that, the stream idle timeout is 300 s. 100 HTTP/2 streams per connection.
  - **NGINX Gateway Fabric** and **F5 NGINX Ingress Controller**: NGINX's `proxy_read_timeout` of 60 s between two reads, and proxy buffering on. F5's controller sets both with annotations (`nginx.org/proxy-read-timeout`, `nginx.org/proxy-buffering`); NGINX Gateway Fabric has no setting for either yet. With buffering on, an older nginx needs `X-Accel-Buffering: no` on an SSE answer; F5's controller 5.8.2 (nginx 1.31.11) streamed without it ([measured](#measured-in-a-cluster)).
- **Front server**: Node's `fetch` gives up after 300 s without a chunk.
- **Quarkus**: `quarkus.http.idle-timeout` is 30 min. Quarkus sets neither `Cache-Control` nor `X-Accel-Buffering` on an SSE answer. The Scaffolder's route sets `Cache-Control: no-cache` itself, and since 1.7.0 `X-Accel-Buffering: no` too ([tta-scaffolder#68](https://github.com/svene/2026-11-29_tta-scaffolder/pull/68)).

A heartbeat every 30 s or so keeps all of these open: the shortest idle limit is 60 s. Envoy Gateway's request timeout is not an idle limit and must be turned off. Without one, the stream breaks after a minute of silence, the client reconnects, and any event sent in the gap is lost, unless the page catches up.

#### Measured in a cluster

A project of Scaffolder 1.6.0 with Hono in front, on k3s 1.35.5 over HTTP, each controller with its defaults, on 2026-12-17 ([#28](https://github.com/svene/2026-12-06_tta/issues/28), [findings](https://github.com/svene/2026-12-06_tta/blob/prototype/sse-cluster/prototypes/sse-cluster/FINDINGS.md)). One silent stream per route, held for 758 s:

| Ingress controller | Heartbeat 30 s | No heartbeat |
|---|---|---|
| Traefik 3.6.13 | open to the end | cut at 300 s, by Node's `fetch` in the Front server |
| F5 NGINX Ingress Controller 5.8.2 | open to the end | cut at 60 s |
| Envoy Gateway 1.10.1 | **cut at 15 s** | cut at 15 s |
| Envoy Gateway 1.10.1, `timeouts.request: 0s` | open to the end | cut at 300 s |

After every cut, the page in Chromium reconnected by itself. On the open streams, a UI event arrived about 10 ms after the POST.

Buffering, behind a plain nginx with its default `proxy_buffering on`:

| nginx | Without `X-Accel-Buffering: no` | With it |
|---|---|---|
| 1.28.3 | nothing arrives, not even the headers; the channel never opens | streams at once |
| 1.31.11 | streams at once | streams at once |

Not tried: TLS and HTTP/2 at the Ingress, several replicas, NGINX Gateway Fabric, and limits outside the cluster such as a cloud load balancer's.

### Streamed multipart in Quarkus

A [prototype](https://github.com/svene/2026-12-06_tta/tree/prototype/hx-multipart/prototypes/hx-multipart) on Quarkus 3.40 and htmx 4.0.2, starting from [the multistream demo](#sources), tried a small helper for `multipart/mixed` against hx-multipart ([hx-multipart in Quarkus](https://github.com/svene/2026-12-06_tta/issues/25)). The helper is about 80 lines: `Part.html(…)`, `Part.event(name, json)`, `Part.heartbeat()` and `.with(header, value)` build parts, and `stream(parts, heartbeat)` turns a `Multi<Part>` into the `Multi<byte[]>` of a resource method with `@Produces("multipart/mixed; boundary=…")`.

- **Framing.** hx-multipart parses a part only once the next delimiter (`CRLF--boundary`) or its `Content-Length` has arrived. The demo writes the delimiter at the start of each part, so every part waited for the next one: it was swapped 1.5 s late, the whole gap between parts. Writing the delimiter right after each part, or a `Content-Length`, swapped every part 1–4 ms after the server wrote it.
- **Event-only part.** A part with `HX-Trigger: {"OrderChanged":{"id":"4711"}}`, `HX-Reswap: none` and an empty body fires the event on the element that opened the stream, with the object as `detail`; it bubbles to `body`, so `hx-trigger="OrderChanged[detail.id=='4711'] from:body"` fetched only the matching component. In htmx 4.0.2 this needs a workaround: a JSON `HX-Trigger` or `HX-Location` in a part throws and ends the stream, because the build hides the parser hx-multipart calls ([htmx bugs found](../upstream/htmx-bugs.md), entry 1). A plain `HX-Trigger: OrderChanged` works, but loses the id.
- **Heartbeat.** A part with an empty body and `HX-Reswap: none` passes without any effect on the page.
- **Request side.** Multipart on the request does not help push. A `multipart/form-data` body is one finished upload, and a streamed `fetch` body is half duplex: the browser gives the page the response only after the request body has ended, so one request cannot carry events up and pushes down at once. An Action's own answer may be `multipart/mixed`; that is the response side again ([Scoped to one request](#scoped-to-one-request)).

**The rules:**

- **The helper writes the delimiter right after each part**, and the closing `--` at the end, so a part is swapped as soon as it is written. It writes no `Content-Length`, so a part needs no byte counting.
- **An event-only part** is `HX-Trigger` with a JSON object, `{"<UI event>": {"id": …}}`, plus `HX-Reswap: none` and an empty body. It carries the id as an SSE UI event does ([Only the component that shows it](#signal-a-ui-event-components-fetch-again)). Until htmx is fixed, the `hx-ui-events` extension bridges the parser (`htmx.__HCON ??= api.HCON` in its `init`); the line does nothing once htmx exposes it.
- **A heartbeat** is an empty part with `HX-Reswap: none`, at the same interval as the SSE heartbeat ([Keep-alive and proxies](#keep-alive-and-proxies)). The helper sends it and stops it when the last part is written.

### Session expiry

A push channel is checked once, when it opens. A [prototype](https://github.com/svene/2026-12-06_tta/tree/prototype/session-expiry/prototypes/session-expiry) in a project made by the Scaffolder, with Quarkus form login (a 20 s session), hx-sse and `hx-ui-events` on htmx 4.0.2, showed what happens when the session expires ([Session expiry on an open SSE stream](https://github.com/svene/2026-12-06_tta/issues/29)):

- **The open stream outlives the session.** Form auth keeps its session in an encrypted cookie and checks it only when a request comes in, so nothing on the server notices the expiry. UI events kept coming 20 s after it.
- **A reconnect after expiry loops.** Form auth answers it with a 302 to the login page, the browser follows it to a `200 text/html`, and hx-sse checks only `ok`: it counts the login page as a connection, resets its backoff and fires `ChannelOpened`. Every component then fetches again, about twice a second for as long as the page stays open.
- **A component's fetch after expiry** gets the login page swapped into the component.

**The rules:**

- **401 for htmx.** A request that carries `HX-Request: true` gets `401` with `HX-Refresh: true` instead of the login redirect. hx-sse's connect and reconnect fetches carry that header too. A browser navigation keeps the 302. In Quarkus, a small route filter or an authentication mechanism that wraps the form mechanism does this. `HX-Refresh` reloads the page, whose own 302 then remembers the page, so after login the user lands on it again. `HX-Redirect: /login.html` sent the user to the fragment's URL after login.
- **The channel reloads on 401.** hx-sse only reports a 401 on reconnect (`htmx:sse:error` with `status: 401`) and keeps retrying with backoff. The `hx-ui-events` extension reloads the page on it, so no page needs its own handler. Its retry of the first connect must let a `401` through to htmx instead of retrying it ([When the first connect fails](server-push/htmx.md#when-the-first-connect-fails)). Unsaved input on the page is lost, as with any reload after the session expired.
- **The server ends every stream after at most the session timeout.** The reconnect then checks the session again, so a page that only watches is sent to login within one timeout, as a page that clicks is. `ChannelOpened` catches up on what the reconnect missed.

With OIDC, the redirect goes to the identity provider, another origin, so the reconnect's `fetch` should fail on CORS and hx-sse should back off instead of looping (*not confirmed*, not tested).

### Fan-out across replicas

This holds for every transport. A page's stream ends at one replica, and the event must reach every replica:

- **Kafka**: the group id defaults to `quarkus.application.name`, so the replicas share one group and each message reaches **one** replica. Only that replica's pages hear about it. A group per replica (`group.id=${quarkus.uuid}`) gives each replica every message. For a live push, keep `auto.offset.reset=latest`. Each restart leaves an abandoned group; the broker drops its offsets 7 days after its last consumer left (`offsets.retention.minutes`).
- **Postgres `LISTEN`/`NOTIFY`**: every session that listens gets every notification, the sender's own replica included. No replay.
- **Redis pub/sub** works too, with no replay and no failover on the pub/sub connection.
- **The Vert.x event bus** (`@ConsumeEvent`) is local, so it does not cross replicas.
- **Inside one JVM**, a channel with `broadcast=true`, or a broadcasting `Multi`, feeds every open stream.

Polling needs none of this: each poll reads the current state from whichever replica answers.

The [rule](server-push/README.md#delivery-sse) takes Kafka where the project runs it, else Postgres where the state is there. Both send after the state is stored, so the refetch reads the new state:

| | `LISTEN`/`NOTIFY` | Kafka topic `ui-events` |
|---|---|---|
| Reaches every replica | yes | yes, with a consumer group per replica |
| Signal after the state is stored | yes | yes, since `broadcast` runs after the commit |
| Replica dies between commit and send | lost | lost |
| Connection drops briefly | lost, repaired by `ChannelOpened` | not lost, the consumer resumes; before its first committed offset, `latest` can skip messages |
| Atomic with the state | possible, in the Service's transaction | only with an outbox table |
| Load | commits with `NOTIFY` queue behind one lock, on the main database | scales further, away from the database |
| Infrastructure | none, if Postgres is there | a broker and a topic with short retention |
| Left behind | nothing | a consumer group per restart, until it expires |
| Own code | none, `tta-fanout-postgres` has the listener and the reconnect loop ([with Quarkus](server-push/quarkus.md#with-postgres-listennotify)) | mostly configuration |

The Postgres column is tried with two and three replicas ([findings](https://github.com/svene/2026-12-06_tta/blob/prototype/listen-notify/prototypes/listen-notify/FINDINGS.md)): an order placed on one replica showed on a page of another after about 25 ms, and no order or final state was lost while a replica was killed, stopped and started under about 100 orders a second. Its lock was not measured at higher rates. The Kafka column is from the documentation, not tried: [consumer configuration](https://kafka.apache.org/documentation/#consumerconfigs_auto.offset.reset) and [`offsets.retention.minutes`](https://kafka.apache.org/documentation/#brokerconfigs_offsets.retention.minutes).

### Threads

A stream holds no thread while it waits, so it stays a `Multi` on the event loop ([Virtual threads with Quarkus](virtual-threads/quarkus.md)). websockets-next and Quarkus REST accept `@RunOnVirtualThread` on their methods, for code that blocks.

## Choose it when…

These are the combinations that make sense. The others (Envelopes over a WebSocket, say) follow from the two tables above.

### Polling with signals

The [Server push](server-push/README.md) Technique's other delivery, and its rule for a component while its record is pending. Choose it when updates are rare or a delay of seconds is fine, the page shows few components, and the project wants no long-lived connections, no heartbeat, no fan-out and nothing new in the Front server. It works through every proxy and in every UI approach.

Accept load that grows with the number of open pages, whether anything changed or not, and a delay of up to one interval.

### SSE with signals

This is TTA's setup today, and the rule of the [Server push](server-push/README.md) Technique. Choose it when changes made elsewhere or asynchronous completions must show within a second, and one event leads to a few fetches. It keeps every data path a fetch of a Component route, so security and tests stay where they are, and it works unchanged with htmx + Hono and Hono in front.

Accept:

- the rules that make it converge (last fetch wins, catch-up on every opening of the channel);
- a heartbeat;
- HTTP/2 at the Ingress, or a limit of six streams per browser across all tabs;
- a fan-out across replicas;
- a burst of fetches for every event.

### SSE or streamed multipart with content

Choose it for progress and streams where fetching again would cost too much or come too late: token-by-token output, a log tail, steps of a long job. Prefer scoping it to one request, so the user's own Action answers its stream in order. Choose multipart when each part should name its own target, swap or trigger, and SSE when a standard format and Quarkus's own support matter more.

Accept:

- the ordering problem for anything that a fetch can also change;
- rendering for each connection's user;
- for htmx + Hono, a hook in the hono extension, and for Hono in front, a pass-through that renders event streams (see [Content: Envelopes](#content-envelopes));
- a departure from the rule that an Action answers nothing to render.

### WebSocket

Choose it when the browser sends often too, as in chat, collaborative editing or presence, or when a single ordered channel for requests and updates is worth giving up htmx's request model.

Accept:

- a protocol of its own;
- a Front server that cannot pass it through with `fetch`;
- an `Origin` check;
- reconnecting only on some close codes;
- a client with no ping.

### Quick picker

```mermaid
flowchart TD
    Q1{Must the browser send<br/>often over the same channel?}
    Q1 -->|yes| WS[WebSocket]
    Q1 -->|no| Q2{Is a delay of seconds fine<br/>and are open pages few?}
    Q2 -->|yes| P[Polling with signals]
    Q2 -->|no| Q3{Would fetching again on each update<br/>cost too much or come too late?<br/>progress, token streams}
    Q3 -->|no| S[SSE with signals]
    Q3 -->|yes| Q4{Should each message<br/>name its own target and swap?}
    Q4 -->|yes| M[Streamed multipart with content,<br/>scoped to one request if possible]
    Q4 -->|no| C[SSE with content,<br/>scoped to one request if possible]
```

## Still to find out

What can still change the rules of [Server push](server-push/README.md), each with its own ticket where there is one:

- **Session expiry with OIDC**: whether a reconnect after expiry backs off on the cross-origin redirect, as expected, instead of looping (see [Session expiry](#session-expiry)).
- **hx-multipart as a channel**: `hx-multipart:connect` holding `GET /ui-events` open like hx-sse, its reconnect with `HX-Last-Part-ID`, and `htmx:multipart:after:connection` firing `ChannelOpened` in `hx-ui-events`. Not tried; its reconnect checks the Content-Type, so unlike hx-sse it should not loop on a login page (see [Session expiry](#session-expiry)).
- **Long polling** (Valim's remedy 2): htmx has no extension for it. It is left out here.

Push to the page that asked, once open here, is decided ([#38](https://github.com/svene/2026-12-06_tta/issues/38), analysis in [research/push-audiences.md](https://github.com/svene/2026-12-06_tta/blob/research/push-audiences/research/push-audiences.md)): it never goes to the one page that asked, but to an Audience given by identity on the one channel; see [Server push: Audience](server-push/README.md#audience).

## Sources

- José Valim, [WebSockets vs. SSE should be about ordering and correctness](https://dashbit.co/blog/websockets-vs-sse), Dashbit, 2026-08-25: the ordering problem and its five remedies.
- [svene/2026-08-02_quarkus-multistream-mixed-response](https://github.com/svene/2026-08-02_quarkus-multistream-mixed-response/tree/6c38826d3584a13469e21c5332f27b2cff93ea35) @ 6c38826: Quarkus 3.15.1 streams a `multipart/mixed` answer as `Multi<byte[]>` of Qute-rendered parts, which htmx 4's `hx-multipart` swaps one by one; `MultipartMixedResourceStreamingTest` checks that the answer streams.
- [htmx bugs found](../upstream/htmx-bugs.md): bugs in htmx 4.0.2 that the prototypes ran into, with workarounds and fix proposals; none reported upstream.
- htmx 4.0.2:
  - `src/htmx.js`: the core buffers the answer; `__determineSyncStrategy`;
  - `src/ext/hx-sse.js` (`htmx:sse:after:connection`, its reconnect and `pauseOnBackground`), `hx-ws.js` and `hx-multipart.js`;
  - [hx-sse](https://four.htmx.org/extensions/hx-sse), [hx-ws](https://four.htmx.org/extensions/hx-ws), [hx-multipart](https://four.htmx.org/extensions/hx-multipart), [hx-sync](https://four.htmx.org/reference/attributes/hx-sync).
- Quarkus 3.40.2 guides:
  - REST: Server-Sent Event support;
  - WebSockets Next: security, broadcast, `auto-ping-interval`;
  - Kafka: "Using unique consumer groups", "Broadcasting messages on multiple consumers";
  - Redis: pub/sub;
  - OIDC code flow: `java-script-auto-redirect`.
- @hono/node-server 2.1.11 (`listener.ts`, `utils.ts`, `websocket.ts`); hono 5.0.1 (`helper/proxy`, `utils/compress.ts`); undici `Client` (`bodyTimeout`).
- ingress-nginx docs: annotations (`proxy-buffering`), ConfigMap (`proxy-read-timeout`, `http2-max-concurrent-streams`), miscellaneous (WebSockets); README (retirement).
- The Ingress controllers that replace ingress-nginx, read 2026-12-12: [research/ingress-idle-limits.md](https://github.com/svene/2026-12-06_tta/blob/research/ingress-idle-limits/research/ingress-idle-limits.md) on a research branch, answering the ticket [The Ingress controller that replaces ingress-nginx, and its idle limits](https://github.com/svene/2026-12-06_tta/issues/27). Its primary sources: Kubernetes blog, [Ingress NGINX Retirement](https://kubernetes.io/blog/2025/11/11/ingress-nginx-retirement/) and the [statement of 2026-01-29](https://kubernetes.io/blog/2026/01/29/ingress-nginx-statement/); Traefik [EntryPoints](https://doc.traefik.io/traefik/reference/install-configuration/entrypoints/), [ServersTransport](https://doc.traefik.io/traefik/reference/routing-configuration/http/load-balancing/serverstransport/) and [Service](https://doc.traefik.io/traefik/reference/routing-configuration/http/load-balancing/service/) references; Envoy Gateway [HTTP Timeouts](https://gateway.envoyproxy.io/docs/tasks/traffic/http-timeouts/) and [API types](https://gateway.envoyproxy.io/docs/api/extension_types/); NGINX [ngx_http_proxy_module](https://nginx.org/en/docs/http/ngx_http_proxy_module.html); F5 NGINX Ingress `config_params.go`; NGINX Gateway Fabric [#2164](https://github.com/nginx/nginx-gateway-fabric/issues/2164).
- The cluster test of 2026-12-17: [findings](https://github.com/svene/2026-12-06_tta/blob/prototype/sse-cluster/prototypes/sse-cluster/FINDINGS.md) on the branch `prototype/sse-cluster`, answering [#28](https://github.com/svene/2026-12-06_tta/issues/28).
- MDN [EventSource](https://developer.mozilla.org/en-US/docs/Web/API/EventSource) (connection limit); RFC 9113 §6.5.2.
- MichaelWest22, [hx-streaming](https://github.com/MichaelWest22/htmx4-extensions/blob/3ed8be0679ece3cd3c324f9be26f56f545f91d01/src/hx-streaming/README.md) README @ 3ed8be0 (2026-07-25): BigPipe-style partials in one chunked response, for page loads and htmx requests; by its own account not a replacement for SSE or WebSocket.
- The Scaffolder's `UiEventsSSE`, `ui-events.js` and `OrderEventReceiver` on main at 1211575; the channel as generated with every UI on main at 0f1f0ab.
- The Envelope push prototype (2026-12-13, branch [prototype/envelope-push](https://github.com/svene/2026-12-06_tta/tree/prototype/envelope-push/prototypes/envelope-push) @ 6f61f6c; two throwaway projects from the tta Scaffolder 0.17.0, htmx-hono and hono-in-front; htmx 4.0.2 with hx-sse, Quarkus SSE as `Multi` with `@RestStreamElementType(APPLICATION_JSON)`, Chromium): the hook in the hono extension, the Accept header, the rendering pass-through, a failing render, targets with hx-partial, lag and stream closing.
