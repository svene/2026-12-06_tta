# Server push with htmx

How the browser side of the [Server push Technique](README.md) is realised with htmx 4, for the UIs that use it: [htmx + Hono](../htmx-hono/README.md) and [Hono in front](../hono-in-front/README.md). The server side is on [Server push with Quarkus](quarkus.md). The Scaffolder generates it with both UIs, with or without Kafka.

## The channel

The shell loads htmx, its `hx-sse` extension and `hx-ui-events`, and opens the channel once, on an element outside every swap target:

```html
<script src="/js/htmx/4.0.2/htmx.js"></script>
<script src="/js/htmx/4.0.2/ext/hx-sse.js"></script>
<script src="/js/hx-ui-events.js"></script>
...
<div id="ui-events-channel" hx-sse:connect="/ui-events" hx-ui-events hx-preserve hidden></div>
```

A boosted navigation and a history restore swap the whole `body`, this element included. `hx-preserve`, which needs the `id`, keeps the element and its open stream across the swap; without it every navigation would close the channel and open a new one.

The three scripts load in this order and none is deferred, so the extensions are registered before htmx processes the page. `hx-ui-events` is a small extension of the project's own. The Scaffolder has no separate file for it: it is `hx-ui-events.ts`, bundled into the UI's one script (`js/hono/hx-hono-<hash>.js` with htmx + Hono, `js/front.js` with Hono in front). It does four things on the element that carries the attribute:

- it fires each named SSE message as an event on `document.body`, with the parsed JSON data as `detail`, and stops hx-sse from swapping the message;
- it fires `ChannelOpened` on `document.body` each time the channel opens, the first time included;
- it retries the page's first connect until the channel opens ([When the first connect fails](#when-the-first-connect-fails));
- in a project with a login, it reloads the page when a reconnect gets a `401`, so the login takes over ([Session expiry](../choosing-server-push.md#session-expiry)). The Scaffolder generates no login and leaves this hook out.

```js
(() => {
  let api;
  const on = (elt) => elt && api.attributeValue(elt, "hx-ui-events") != null;
  htmx.registerExtension("ui-events", {
    init: (internalAPI) => { api = internalAPI; },
    htmx_sse_before_message: (elt, detail) => {
      if (!on(elt)) return;
      const m = detail.message;
      if (!m.event) return;
      let data = {};
      try { data = m.data ? JSON.parse(m.data) : {}; } catch {}
      if (typeof data !== "object" || data === null || Array.isArray(data)) data = {};
      htmx.trigger(document.body, m.event, data);
      return false;
    },
    htmx_before_request: (elt, {ctx}) => {
      if (!on(elt)) return;
      if (api.htmxProp(elt).sse) return false; // open, or hx-sse is reconnecting it: never a second stream
      clearTimeout(ctx.requestTimeout); // it would end the retries; connect() times each attempt instead
      ctx.request.cache = "no-store"; // see "One channel per tab"; hx-sse reconnects with the same request
      ctx.fetch = (url, request) => connect(elt, url, request); // see "When the first connect fails"
    },
    htmx_sse_after_connection: (elt) => {
      if (on(elt)) htmx.trigger(document.body, "ChannelOpened", {});
    },
    htmx_sse_error: (elt, detail) => {
      if (on(elt) && detail.status === 401) location.reload();
    },
  });
})();
```

A message without an event name (a heartbeat comment never reaches the hooks) is left alone. Where the page sets the `extensions` whitelist in `htmx-config`, it lists `sse` and `ui-events`.

### One channel per tab

Firefox lets a second request for a URL wait until the answer to the first is complete, and a stream never is. So without `cache: "no-store"` on the request, only one tab gets a channel: a second one hears no signal, and `ChannelOpened` never fires in it. `EventSource` avoids this by itself, but hx-sse uses `fetch`. A `Cache-Control: no-store` in the *answer* does not help. Chromium does not wait, so tests that run only there miss it. It is on the list of [htmx bugs found](../../upstream/htmx-bugs.md).

The Scaffolder generates this in all its UIs since 2.0.0 ([PR 127](https://github.com/svene/2026-11-29_tta-scaffolder/pull/127)). Projects of older versions have the bug.

### Dev reload

In development the channel also carries the UI event `DevReload`, with the build id of the browser script in its data ([Dev mode](quarkus.md#dev-mode)). The extension remembers the first id it gets and reloads the page when a later one differs. In `htmx_sse_before_message`, before the `htmx.trigger`, with `let buildId;` beside `let api;`:

```js
if (m.event === "DevReload") {
  if (buildId !== undefined && data.id !== buildId) location.reload();
  buildId ??= data.id;
}
```

The server sends the id on every opening as well as on every change, so a page whose channel was down during a rebuild reloads when it reconnects. Production never sends the event.

### When the first connect fails

hx-sse reconnects only a stream that has been open once. On its own it does not try again when the very first `GET /ui-events` of a page fails, for example with a `503` during a deploy: the page would have no channel, and `ChannelOpened` would never fire, until the page is loaded again. So `hx-ui-events` retries the first connect itself.

**The first connect stays one pending htmx request, and the retries happen inside it.** In `htmx_before_request` the extension replaces `ctx.fetch` for the channel element with a function that tries until an event stream answers:

```js
async function connect(elt, url, request) {
  const given = request.signal;
  for (let delay = 500; ; delay = Math.min(delay * 2, 60_000)) {
    const attempt = new AbortController();
    const abort = () => attempt.abort();
    given.addEventListener("abort", abort); // kept on success: aborting the request still ends the stream
    const timeout = setTimeout(abort, htmx.config.defaultTimeout);
    try {
      const response = await fetch(url, {...request, signal: attempt.signal});
      if (response.status === 401) return response; // only with a login: htmx follows its HX-Refresh
      if (response.ok && response.headers.get("content-type")?.includes("text/event-stream")) return response;
    } catch {
      // network error or timeout: try again
    } finally {
      clearTimeout(timeout);
    }
    given.removeEventListener("abort", abort);
    attempt.abort(); // frees the connection of an answer nobody reads
    await new Promise((resolve) => setTimeout(resolve, delay * (0.7 + Math.random() * 0.6)));
    if (given.aborted || !elt.isConnected) throw new DOMException("The channel element is gone", "AbortError");
  }
}
```

- **What is retried**: a network error, a timeout (`htmx.config.defaultTimeout`, 60 s), an error status, and a `200` that is not `text/event-stream`. There is no limit. The delays are those of hx-sse's own reconnect: 500 ms, doubled up to 60 s, with 30 % jitter.
- **Never two streams.** htmx and hx-sse see a single slow request. hx-sse takes over the one good response, and its own reconnect starts only after that, so the two never meet. Do not trigger the connect again from outside (`htmx.process`, a timer, `htmx:error`): each of these issues a second request, which can become a second stream that delivers every event twice. The guard in `htmx_before_request` also covers a channel element that is processed again while it is open or reconnecting.
- **No error banner** for the channel's first connect, because htmx sees no failed request. The page does itself what the banner would ask the user to do. The page does not show that live updates are missing meanwhile; components that [poll while pending](#polling-while-pending) still get their result.
- **With a login, a `401` is not retried.** It goes back to htmx, whose handling of `HX-Refresh: true` reloads the page into the login ([Session expiry](quarkus.md#session-expiry)). Without that line the page would retry the `401` for as long as it stays open. The `htmx_sse_error` hook does not help here: hx-sse fires that event only for a stream that has been open. This follows from the htmx 4.0.2 source and is not tested; the Scaffolder generates no login and leaves the line out.

The Scaffolder generates the retry with both UIs since [PR #49](https://github.com/svene/2026-11-29_tta-scaffolder/pull/49), released in 1.3.0. A project generated with 1.2.0 does not have it.

## A component that listens

A component lists the UI events it shows, `ChannelOpened` for the catch-up, and the sync rule:

```html
<!-- shows many records: no filter -->
<section hx-get="/c/reservations"
         hx-trigger="load, ReservationAccepted from:body, ReservationConfirmed from:body, ChannelOpened from:body"
         hx-sync="this:queue last"></section>

<!-- shows one record: filter by the id in the event's data -->
<div hx-get="/c/reservations/17"
     hx-trigger="ReservationConfirmed[detail.id=='17'] from:body, ChannelOpened from:body"
     hx-sync="this:queue last"></div>
```

- **`hx-sync="this:queue last"`** on every listening component: while a fetch runs, one more waits, with the values of the latest event. htmx's default is `queue first` ([The last fetch wins](../choosing-server-push.md#signal-a-ui-event-components-fetch-again)).
- **The element survives its own swap.** `queue last` works only on an element that stays: the waiting fetch belongs to the element it started from. A component swaps its content (htmx's default, as above, where the Component route answers the content only) or, where the answer contains the component's own element, uses `hx-swap="outerMorph"`. With `outerHTML` the first answer replaces the element; the waiting fetch is still sent, but htmx drops its answer, so the page stays on the older state until the next event.
- **A form is the exception.** A component that holds a form the user fills in does not list `ChannelOpened`, because a fetch on a reopened channel would wipe what was typed. It fetches only on the UI event that says it was submitted, with `hx-swap="outerHTML"`: the form must come back empty, and a morph keeps the typed values. The dropped answer does no harm there, because it is the same empty form. A form *inside* a component that refetches needs [`hx-morph-skip-children`](#keeping-a-part-of-a-component-hx-morph-skip-children).
- **`throttle:`** only where many open pages listen to a busy stream, never `delay:`: `hx-trigger="OrderReceived from:body throttle:1s"`. For 30 pages and 60 events in 5 s, `throttle:1s` cut the fetches from 717 to 180; `delay:` showed nothing until the stream stopped ([Load](../choosing-server-push.md#signal-a-ui-event-components-fetch-again)).
- **The id is text.** The server writes ids as JSON strings, so the filter compares strings: `detail.id=='17'`.

With htmx + Hono the template renders these attributes; with Hono in front, the Front server renders them the same way. Nothing on the channel differs between the two: the Front server passes `/ui-events` through unchanged.

### Keeping a part of a component: `hx-morph-skip-children`

A component that refetches may contain a part that its answer must not touch: a form with typed text, or a part that loads itself. `outerMorph` alone is not enough. The answer holds that part in its initial state, so the morph would put a loaded part back to its placeholder. `hx-morph-skip-children` on a block makes the morph leave the block's children alone:

```html
<div id="occupied-tables" hx-get="/c/occupied-tables"
     hx-trigger="ReservationConfirmed from:body, GuestsLeft from:body, ChannelOpened from:body"
     hx-sync="this:queue last" hx-swap="outerMorph">
  <div class="box" id="table-4">
    Table 4, 3 guests
    <!-- the id names the booking, not the table -->
    <div id="orders-of-booking-17" hx-morph-skip-children>
      <div hx-get="/c/table-orders?id=4" hx-trigger="load" hx-swap="outerHTML"></div>
    </div>
  </div>
</div>
```

- **The block's id names the record it belongs to.** The morph keeps a block whose id is in both the old and the new content. A new id is inserted as new content and loads itself. Here the orders belong to a booking: while the same guests sit at table 4, the typed order stays; when new guests sit down, the id changes and they get an empty form and their own list. With the table's number as the id, they would see the previous guests' text.
- **The block refreshes itself.** The outer component's answer no longer reaches the children, so whatever changes in there listens to its own UI events. Here the order list lists `OrderPlaced` and `ChannelOpened`.
- **The block's own attributes are still updated.** `hx-morph-skip` is the stricter variant: the element stays as it is, attributes included.
- **It works only with a morph** (`outerMorph`, `innerMorph`). With `outerHTML` or `innerHTML` the block is replaced like everything else.

## Polling while pending

The Component route renders a pending record with a trigger that also polls, and a finished one without:

```html
<!-- pending -->
<div hx-get="/c/reservations/17"
     hx-trigger="every 2s, ReservationConfirmed[detail.id=='17'] from:body, ChannelOpened from:body"
     hx-sync="this:queue last" hx-swap="outerMorph">
  Waiting for confirmation… 12 s
</div>

<!-- confirmed: no `every`, so polling ends with this swap -->
<div hx-get="/c/reservations/17"
     hx-trigger="ReservationConfirmed[detail.id=='17'] from:body, ChannelOpened from:body"
     hx-sync="this:queue last" hx-swap="outerMorph">
  Table 4, confirmed
</div>
```

The answer contains the element itself, and `outerMorph` updates it in place: the changed `hx-trigger` takes effect, so the polling stops, and a waiting fetch survives ([A component that listens](#a-component-that-listens)). The "12 s" is computed by the server from the stored start time on each fetch; the page counts nothing itself.

## With htmx + Hono: keep `text/event-stream` in Accept

The hono extension sets `Accept: application/json` for the Component routes it fetches. It must leave the channel's request alone, or keep `text/event-stream` in its Accept: Quarkus answers `GET /ui-events` with `406` otherwise ([Content: Envelopes](../choosing-server-push.md#content-envelopes)).

## Testing

With Playwright ([End-to-end testing](../e2e-testing/README.md)):

- **A second page sees a change**: open two pages, act on the first, and expect the second to show the change without a reload.
- **Pending turns finished**: make a reservation, expect "Waiting…", then the confirmed text, with no reload in between.
- **Typed text survives**: type into a form inside a refetching component on one page, cause the refetch from another, and expect the text to stay. Then change the record the block belongs to, and expect an empty form ([hx-morph-skip-children](#keeping-a-part-of-a-component-hx-morph-skip-children)).
- **The first connect is retried**: block `/ui-events` with `page.route` before one page loads, make a change from another page, and expect the first page *not* to show it; otherwise the test proves nothing. Then `unroute`, and expect the change without a reload. Run it once with an aborted request and once with a `503`. The delay grows while the block lasts, so allow 60 s for the change to appear and raise the test's own timeout.
- **One stream only**: with `/ui-events` blocked, call `htmx.process` on the channel element, unblock, and expect exactly one `ChannelOpened` and one `200` answer. Wait about 2 s before counting, so that a second stream has time to show up.
- **The channel outlives a navigation**: click through the Menu, go back and forward, and expect a single `/ui-events` request in all; then push an event and expect the component to refetch.
- **Catch-up**: remove the channel element from the page, make a change through the API, put the element back, call `htmx.process` on it, and expect the change. This covers `ChannelOpened` and the fetch it leads to, not a real network gap. Two obvious ways to make a gap in an open stream do not work:
  - Playwright's `setOffline` does not end a stream that is already open; messages still arrive.
  - Blocking `/ui-events` with `page.route` before the page loads tests the retry of the first connect (above), not hx-sse's reconnect. Blocking it makes a gap only for a stream that was open and that the server then ends.
- **Two events in a row**: fire a second UI event while the first fetch runs, and expect the newest state. This catches a component that loses its waiting fetch to `outerHTML`.
- **Dev reload**: in dev mode, change the bundle and expect the page to reload. Against the packaged application, expect the channel to open and send no `DevReload`.

## htmx bugs

htmx 4.0.2 has two bugs that the prototypes ran into, collected in [htmx bugs found](../../upstream/htmx-bugs.md) with workarounds; neither affects the channel above:

1. `htmx.__HCON` is undefined in the dist build, so hx-multipart cannot parse JSON part headers (workaround: `htmx.__HCON ??= api.HCON` in an extension's `init`).
2. The hx-sse reconnect treats any `ok` response as a stream, so a login page answered with `200` makes it loop; the `401` from [Session expiry](quarkus.md#session-expiry) avoids that.

## Sources

- htmx 4.0.2 `dist/ext/hx-sse.js`: `htmx:sse:before:message`, `htmx:sse:after:connection`, `htmx:sse:error` with `{connection, error, status}`, its reconnect and `pauseOnBackground`.
- [svene/2026-11-29_tta-scaffolder#35](https://github.com/svene/2026-11-29_tta-scaffolder/issues/35), the first build of this page's rules: `outerHTML` losing the waiting fetch, the form exception, and the catch-up test. Checked again on 2026-12-15 with htmx 4.0.2 in Chrome 158: the three swap styles under two events, the end of polling with `outerMorph`, a failed first connect (network error and `503`), and `setOffline` on an open stream.
- The Scaffolder's other three parts, main at 0f1f0ab: [PR #45](https://github.com/svene/2026-11-29_tta-scaffolder/pull/45) (pending reservations, `hx-morph-skip-children` with the booking's id and its Playwright test), [PR #46](https://github.com/svene/2026-11-29_tta-scaffolder/pull/46) (orders and the other pages), [PR #47](https://github.com/svene/2026-11-29_tta-scaffolder/pull/47) (dev reload on the channel).
- [svene/2026-11-29_tta-scaffolder#43](https://github.com/svene/2026-11-29_tta-scaffolder/issues/43), the design of the first connect's retry and what its prototype showed (htmx 4.0.2, Chromium 159); built in [PR #49](https://github.com/svene/2026-11-29_tta-scaffolder/pull/49), main at 968c138.
- htmx 4.0.2 `dist/htmx.js`: `ctx.fetch` and `htmx:before:request`, the handling of `HX-Refresh`, the config `morphSkip` and `morphSkipChildren`, and how the morph matches elements by id.
- The prototypes listed in [Server push: Sources](README.md#sources); the extension as written on [prototype/session-expiry](https://github.com/svene/2026-12-06_tta/tree/prototype/session-expiry/prototypes/session-expiry) @ bbd3053, with the `401` reload moved into it from the page.
