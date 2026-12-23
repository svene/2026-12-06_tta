# Server push

When something changes that an open page shows, and the page did not ask, the server sends a [UI event](../../../GLOSSARY.md#ui): a signal with a name and an optional id. The components that show the changed data fetch their [Component route](../../../GLOSSARY.md#ui) again, exactly as they do after an [Action](../../../GLOSSARY.md#ui). The push never carries what to show ([ADR 0009](../../adr/0009-signals-not-content.md)). [Server push with Quarkus](quarkus.md) shows how Quarkus and Maven realise it, and [Server push with htmx](htmx.md) shows the browser side. [Choosing how the server pushes to the browser](../choosing-server-push.md) compares every way of doing it, including the ones this Technique leaves out, with the evidence behind each rule below.

## What it is

An Action answers a UI event in its own response, and the components that show the changed data fetch again. That needs nothing more as long as the change is done when the response leaves. Three cases need more:

- **asynchronous completion**: the Action only starts the change, and the result exists only later;
- **changes made elsewhere**: another user, another system or a scheduled job changes data an open page shows;
- **progress**: a long-running job is not done yet.

The Technique answers all three with one idea: **a result is state, and the push only signals it.** The server stores what happened, and a UI event tells the open pages that it changed. A page that missed the signal still shows the result the next time it fetches, so nothing depends on the signal arriving.

Every way of pushing answers two questions:

1. **What the push carries.** Here always a signal: a UI event with an optional id in its data. Pushed content, rendered HTML or [Envelopes](../../../GLOSSARY.md#ui), is not part of the Technique ([Content: rendered HTML](../choosing-server-push.md#content-rendered-html), [Content: Envelopes](../choosing-server-push.md#content-envelopes)).
2. **How it travels.** A project picks one of three deliveries:
   - **none**: only Actions change what a page shows, and every Action answers its own UI event;
   - **polling**: components fetch again on an interval;
   - **SSE**: one [Push channel](../../../GLOSSARY.md#ui) per page, `GET /ui-events`.

   A WebSocket and a streamed `multipart/mixed` channel are known ways too, without a rule here ([WebSocket](../choosing-server-push.md#websocket), [hx-multipart as a channel](../choosing-server-push.md#still-to-find-out)).

```mermaid
sequenceDiagram
  participant B as Browser
  participant R as UI Receiver
  participant H as Handler
  participant E as EventReceiver
  B->>R: Action (POST)
  R->>H: call
  H-->>R: stored as pending
  R-->>B: 2xx, HX-Trigger: ReservationAccepted
  Note over H: later, on a virtual thread
  H->>H: store the result
  H-)E: CDI event
  E-)B: event: ReservationConfirmed<br/>data: {"id":"17"}
  B->>R: GET Component route (only the component with id 17)
  R-->>B: Envelope: confirmed
```

## Where it sits in TTA

```mermaid
flowchart LR
  subgraph inbound["inbound (the UI's Technology module)"]
    R[UI Receivers<br/>Component routes, Actions]
    E[EventReceiver]
    C["GET /ui-events<br/>(the channel)"]
  end
  subgraph core[core]
    H[Handler] -- fires --> EV([CDI event])
  end
  R --> H
  EV -. observed by .-> E
  E --> C
```

- **Core.** The [Handler](../../../GLOSSARY.md#roles) stores the result and fires a plain CDI event, such as `ReservationConfirmed(id)`. It knows no browser, no channel and no UI event. There is no new [SPI](../../../GLOSSARY.md#roles): an event is enough, because the core does not need an answer.
- **Inbound.** An EventReceiver in the UI's inbound [Technology module](../../../GLOSSARY.md#structure) observes the event and broadcasts the UI event on the channel. It belongs to the inbound module because the browser opened the channel, as an HTTP response belongs to the direction of its request. Unlike other Receivers it calls no Handler. The channel itself, `GET /ui-events`, is cross code of the same module.
- **Outbound.** Nothing. The [fan-out](../../../GLOSSARY.md#ui) across replicas starts inside the channel, not in the core: it carries UI events, so it is no Service and has no SPI.

The Technique works the same with every UI approach ([Choosing a UI approach](../choosing-a-ui.md)): a component fetches its Component route, whoever renders it. With [htmx + Hono](../htmx-hono/README.md) the browser renders the Envelope; with [Hono in front](../hono-in-front/README.md) the channel passes through the Front server unchanged.

## Rules

### Payload: a signal

- **A push is a UI event.** It has a name and, optionally, the id of the changed record in its data: `event: ReservationConfirmed` with `data: {"id":"17"}`. The id is never in the SSE `id:` field, which is the stream's Last-Event-ID and sticks to every later message ([Only the component that shows it](../choosing-server-push.md#signal-a-ui-event-components-fetch-again)).
- **The component fetches again.** A component that shows the changed data lists the UI event in its trigger and fetches its Component route. A component that shows one record filters by the id; one that shows many leaves the filter out.
- **A result is state.** A later result is stored by the server before it is signalled. The push carries no data beyond the id, so it needs no authorisation per message, and every fetch is authorised as usual.

### Delivery: none

Nothing to add. Each Action answers its UI event in its own response; other pages show a change on their next fetch.

### Delivery: polling

A component that must show changes made elsewhere fetches again on an interval, `every <interval>`, and carries `hx-sync="this:queue last"`, so a slow fetch is never overtaken by an older answer. Pick the interval per component. Polling needs no channel, no heartbeat and no fan-out: each poll reads the current state from whichever replica answers.

### Delivery: SSE

- **One channel per page.** Every page opens `GET /ui-events` once, on an element that is never swapped. All UI events of the page travel on it.
- **The browser fires each UI event on `body`.** A small browser extension on the channel element, `hx-ui-events`, fires each named message as an event on `document.body`, with the parsed JSON data as its `detail`. A component listens with `from:body` and filters by `detail.id` ([Server push with htmx](htmx.md)).
- **Catch up on every opening.** Every time the channel opens, the first time included, the page fires the UI event `ChannelOpened`, and every component that shows data and fetches on UI events lists it too: `hx-trigger="ReservationConfirmed from:body, ChannelOpened from:body"`. Events sent while the channel was down are lost; the fetch on `ChannelOpened` reads what they would have signalled. A component that holds a form the user fills in leaves it out, because the fetch would wipe what was typed. There is no replay by `Last-Event-ID` ([Catch up after a gap](../choosing-server-push.md#signal-a-ui-event-components-fetch-again)).
- **The last fetch wins.** Every component that fetches on UI events carries `hx-sync="this:queue last"`. htmx's default, `queue first`, sends the values of an older event when a request waits; `drop` loses events; `replace` shows nothing under a steady stream. The component's element must survive its own swap, so it swaps its content or morphs (`hx-swap="outerMorph"`): `outerHTML` replaces the element, and the answer to the waiting fetch is lost with it ([A component that listens](htmx.md#a-component-that-listens), [The last fetch wins](../choosing-server-push.md#signal-a-ui-event-components-fetch-again)).
- **Throttle where many viewers meet a busy stream.** A component carries no trigger modifier by default. Where many open pages listen to an event that comes often, it adds `throttle:` with an interval chosen for that case: `hx-trigger="OrderReceived from:body throttle:1s"`. It never uses `delay:`, which is a debounce: under a steady stream, no page changes until the stream stops ([Load](../choosing-server-push.md#signal-a-ui-event-components-fetch-again)).
- **A heartbeat.** The server writes an SSE comment line, `:`, every 30 s, configurable, on every open stream. The shortest idle limit between browser and system is 60 s (NGINX-based Ingress controllers). Envoy Gateway ends any response after its route request timeout of 15 s, heartbeat or not, so its route turns that timeout off ([Keep-alive and proxies](../choosing-server-push.md#keep-alive-and-proxies)).
- **No buffering on the way.** The channel's answer carries `X-Accel-Buffering: no`. Without it, an older nginx with its default buffering holds back the whole stream, headers included, and the page never sees the channel open ([Keep-alive and proxies](../choosing-server-push.md#keep-alive-and-proxies)).
- **Session expiry.** Where the project has a login ([Session expiry](../choosing-server-push.md#session-expiry)):
  - a request with `HX-Request: true` that is not authenticated gets `401` with `HX-Refresh: true` instead of the login redirect; a browser navigation keeps the redirect;
  - the channel reloads the page when its reconnect gets a `401`;
  - the server ends every stream after at most the session timeout, so the reconnect checks the session again.
- **Every replica gets every message.** A page's stream ends at one replica, so with several replicas a [fan-out](../../../GLOSSARY.md#ui) carries every UI event to all of them, after the state is committed, and each replica writes to its own streams. Which one ([compared](../choosing-server-push.md#fan-out-across-replicas), [with Quarkus](quarkus.md#fan-out-across-replicas)):

  | The project | Fan-out |
  |---|---|
  | runs one replica | none |
  | runs Kafka, wherever the state is | a dedicated topic, such as `ui-events`, with a consumer group per replica |
  | has its state in Postgres, and no Kafka | Postgres `LISTEN`/`NOTIFY` |
  | has neither | Redis pub/sub |

- **Catch up after a gap in the fan-out.** A replica whose connection to the fan-out was down has missed UI events, while its pages' streams stayed open. Once it is back, the replica sends `ChannelOpened` to all its open streams.
- **A fan-out failure breaks no request and takes no replica out of service.** A UI event that cannot be sent goes to the replica's own streams only.

### Audience

Who a UI event reaches is decided on the server, from the identity the channel opened with: everyone, a tenant, a role, or a user (all tabs and devices of that user; the session when there is no login). There are no groups a page chooses, and the channel takes no parameters. A project with more than one audience names each by a path of stable ids that always starts with the tenant, such as `t20260131-1/role/clerk` or `t20260131-1/user/8f3a…`; each message carries its path, and each replica delivers it to its own streams whose audience matches.

A component that shows one record does not join a group of that record. It listens on an audience the user already belongs to and filters by the id in the browser. This lets the bare fact "record 17 changed" reach that wider audience; where the id alone is sensitive, the server narrows the audience ([research/push-audiences.md](https://github.com/svene/2026-12-06_tta/blob/research/push-audiences/research/push-audiences.md)).

The Scaffolder's projects are single-tenant and have one audience, everyone: every UI event reaches every open page.

The later result of an Action goes to the user who acted, not to the one page that asked: the user may have closed it or reloaded.

### Actions

An Action answers `HX-Trigger` with its UI event, so the tab that acted fetches at once. When other tabs or other users may show the same data, the server also pushes the same UI event. The tab that acted then fetches twice; this is accepted. Sending to everyone "except the sender" is not part of the Technique.

## Applying it to a new feature

1. **Store the result.** Decide what the Handler stores when the work ends, and what it stores while the work runs.
2. **Pending is state.** An Action that starts long work answers at once and stores the work as pending, with its start time. The Component route renders "pending" from that state. The page never holds a pending indicator of its own, so a reload, a second tab or another user sees the same.
3. **Fire a CDI event** in the Handler when the stored state changes, and write the EventReceiver that turns it into a UI event, with the id where a component shows one record.
4. **Name the UI event** in the project's list of UI event names, so templates and Receivers use the same name.
5. **List it in the triggers** of every component that shows the data, together with `ChannelOpened` and with `hx-sync="this:queue last"`, and swap so that the element survives: its content, or `hx-swap="outerMorph"`, never `outerHTML`. A form the user fills in is [the exception](htmx.md#a-component-that-listens). Filter by `detail.id` where the component shows one record.
6. **Poll while pending.** The pending template renders a trigger that also polls: `hx-trigger="every 2s, ReservationConfirmed[detail.id=='17'] from:body"`. The finished template has no `every`, so polling ends with the first fetch that sees the result, and a missed signal costs at most one interval. Each feature picks its interval; long jobs poll slower, such as every 10 s.
7. **Progress is polled state.** The time shown ("waiting 12 s") and the steps of a long job come from stored state, rendered on each fetch. Progress is not a stream.

## Testing

- **Core.** A Handler test checks the stored state (pending, then done) and that the event fires, without a channel.
- **The channel.** A test opens `GET /ui-events` with a plain HTTP client, checks `text/event-stream` and `X-Accel-Buffering: no`, triggers the change, and reads the named message with its id in the data. A test with a short configured interval reads the heartbeat.
- **Across replicas**, where the project runs several: a change on one replica shows on a page of another, and after the fan-out was down the pages end on the newest state.
- **The Component route** renders pending and finished from stored state, and only the pending answer polls.
- **End to end.** A browser test ([End-to-end testing](../e2e-testing/README.md)) checks that a second page sees a change made on the first, that a pending item turns finished without a reload, that a page catches up after the channel reopens, and that a second event during a running fetch still ends on the newest state.

## Trade-offs

What it buys:

- **It converges.** Every fetch reads the whole current state, so a late, lost, duplicated or reordered signal costs at most a superfluous fetch, never a wrong page ([The ordering problem](../choosing-server-push.md#the-ordering-problem)).
- **Security and tests stay where they are.** Every data path is a fetch of a Component route, authorised and tested as usual.
- **Every UI approach works the same**, and the Front server passes the channel through unchanged.
- **It is small:** one channel, one extension, a few trigger rules.

What it costs:

- **A burst of fetches for every event**: one per listening component on every open page. `hx-sync="this:queue last"` limits a component to one fetch per fetch duration, and `throttle:` limits it further.
- **One extra round trip** after each signal.
- **With SSE**: a long-lived connection per page, a heartbeat, a fan-out across replicas, and an Ingress set up for long responses. Over HTTP/1.1 a browser holds at most six connections per host across all its tabs.
- **A page can be without a channel for a while, and does not say so.** The first connect and a broken stream are both retried, with a delay that grows to 60 s, so after a long outage a page may need up to about 80 s to follow again. hx-sse reconnects only a stream that was open once, so the project's own extension retries the first connect ([When the first connect fails](htmx.md#when-the-first-connect-fails)).
- **No streamed output.** Token-by-token output or a log tail would need content pushed in order; that is [SSE or streamed multipart with content](../choosing-server-push.md#sse-or-streamed-multipart-with-content), outside this Technique.

Rejected: pushing content (rendered HTML or Envelopes) as the rule, see [ADR 0009](../../adr/0009-signals-not-content.md).

SSE through the Front server holds in a real cluster, with the heartbeat and behind Traefik, F5 NGINX Ingress Controller and Envoy Gateway ([#28](https://github.com/svene/2026-12-06_tta/issues/28), [what was measured](../choosing-server-push.md#measured-in-a-cluster)). Not tried there: TLS and HTTP/2 at the Ingress, and several replicas.

## Sources

- The cluster test of 2026-12-17: [findings](https://github.com/svene/2026-12-06_tta/blob/prototype/sse-cluster/prototypes/sse-cluster/FINDINGS.md) on the branch `prototype/sse-cluster`.
- The fan-out across replicas: the decisions on [#101](https://github.com/svene/2026-12-06_tta/issues/101#issuecomment-7993704271), and the prototype with two replicas on one Postgres, branch [prototype/listen-notify](https://github.com/svene/2026-12-06_tta/tree/prototype/listen-notify/prototypes/listen-notify).
- The decisions: [#31](https://github.com/svene/2026-12-06_tta/issues/31) (comment of 2026-12-13), on the wayfinder map [Server push](https://github.com/svene/2026-12-06_tta/issues/22).
- The evidence, collected in [Choosing how the server pushes to the browser](../choosing-server-push.md), from these prototypes on htmx 4.0.2:
  - [hx-sync under a burst](https://github.com/svene/2026-12-06_tta/issues/23), branch [prototype/hx-sync-burst](https://github.com/svene/2026-12-06_tta/tree/prototype/hx-sync-burst/prototypes/hx-sync-burst);
  - [Catch-up on reopen](https://github.com/svene/2026-12-06_tta/issues/24), branch [prototype/sse-catch-up](https://github.com/svene/2026-12-06_tta/tree/prototype/sse-catch-up/prototypes/sse-catch-up);
  - [UI event with an id](https://github.com/svene/2026-12-06_tta/issues/39), branch [prototype/sse-event-id](https://github.com/svene/2026-12-06_tta/tree/prototype/sse-event-id/prototypes/sse-event-id) @ 7c22e78;
  - [Load: fetches per burst](https://github.com/svene/2026-12-06_tta/issues/30), branch [prototype/burst-load](https://github.com/svene/2026-12-06_tta/tree/prototype/burst-load/prototypes/burst-load) @ 576b7fa;
  - [Session expiry on an open SSE stream](https://github.com/svene/2026-12-06_tta/issues/29), branch [prototype/session-expiry](https://github.com/svene/2026-12-06_tta/tree/prototype/session-expiry/prototypes/session-expiry) @ bbd3053;
  - the rejected content push: [hx-multipart in Quarkus](https://github.com/svene/2026-12-06_tta/issues/25), branch [prototype/hx-multipart](https://github.com/svene/2026-12-06_tta/tree/prototype/hx-multipart/prototypes/hx-multipart) @ 74bcbd2, and [Envelopes pushed](https://github.com/svene/2026-12-06_tta/issues/26), branch [prototype/envelope-push](https://github.com/svene/2026-12-06_tta/tree/prototype/envelope-push/prototypes/envelope-push) @ 6f61f6c.
- Audiences: [research/push-audiences.md](https://github.com/svene/2026-12-06_tta/blob/research/push-audiences/research/push-audiences.md) @ 4438cb5, answering [#38](https://github.com/svene/2026-12-06_tta/issues/38).
- Keep-alive: [research/ingress-idle-limits.md](https://github.com/svene/2026-12-06_tta/blob/research/ingress-idle-limits/research/ingress-idle-limits.md), answering [#27](https://github.com/svene/2026-12-06_tta/issues/27).
- José Valim, [WebSockets vs. SSE should be about ordering and correctness](https://dashbit.co/blog/websockets-vs-sse), Dashbit, 2026-08-25: the ordering problem; a refresh signal is his remedy 4.
- Hotwire, [Turbo handbook: page refreshes](https://turbo.hotwired.dev/handbook/page_refreshes), and 37signals, [A happier happy path in Turbo with morphing](https://dev.37signals.com/a-happier-happy-path-in-turbo-with-morphing/): Turbo 8 moved from pushing rendered content to broadcasting a refresh signal.
