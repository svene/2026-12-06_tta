# Server push with htmx

How the browser side of the [Server push Technique](README.md) is realised with htmx 4, for the UIs that use it: [htmx + Hono](../htmx-hono/README.md) and [Hono in front](../hono-in-front/README.md). The server side is on [Server push with Quarkus](quarkus.md). The Scaffolder generates this once [svene/2026-11-29_tta-scaffolder#29](https://github.com/svene/2026-11-29_tta-scaffolder/issues/29) is done; until then its Kafka projects open a plain `EventSource` in `js/ui-events.js`.

## The channel

The shell loads htmx, its `hx-sse` extension and `hx-ui-events`, and opens the channel once, on an element outside every swap target:

```html
<script src="/js/htmx/4.0.2/htmx.js"></script>
<script src="/js/htmx/4.0.2/ext/hx-sse.js"></script>
<script src="/js/hx-ui-events.js"></script>
...
<div hx-sse:connect="/ui-events" hx-ui-events></div>
```

`hx-ui-events` is a small extension of the project's own (`js/hx-ui-events.js`). It does three things on the element that carries the attribute:

- it fires each named SSE message as an event on `document.body`, with the parsed JSON data as `detail`, and stops hx-sse from swapping the message;
- it fires `ChannelOpened` on `document.body` each time the channel opens, the first time included;
- it reloads the page when a reconnect gets a `401`, so the login takes over ([Session expiry](../choosing-server-push.md#session-expiry)).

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
- **`throttle:`** only where many open pages listen to a busy stream, never `delay:`: `hx-trigger="OrderReceived from:body throttle:1s"`. For 30 pages and 60 events in 5 s, `throttle:1s` cut the fetches from 717 to 180; `delay:` showed nothing until the stream stopped ([Load](../choosing-server-push.md#signal-a-ui-event-components-fetch-again)).
- **The id is text.** The server writes ids as JSON strings, so the filter compares strings: `detail.id=='17'`.

With htmx + Hono the template renders these attributes; with Hono in front, the Front server renders them the same way. Nothing on the channel differs between the two: the Front server passes `/ui-events` through unchanged.

## Polling while pending

The Component route renders a pending record with a trigger that also polls, and a finished one without:

```html
<!-- pending -->
<div hx-get="/c/reservations/17"
     hx-trigger="every 2s, ReservationConfirmed[detail.id=='17'] from:body, ChannelOpened from:body"
     hx-sync="this:queue last" hx-swap="outerHTML">
  Waiting for confirmation… 12 s
</div>

<!-- confirmed: no `every`, so polling ends with this swap -->
<div hx-get="/c/reservations/17"
     hx-trigger="ReservationConfirmed[detail.id=='17'] from:body, ChannelOpened from:body"
     hx-sync="this:queue last" hx-swap="outerHTML">
  Table 4, confirmed
</div>
```

The element replaces itself (`outerHTML`), so the swap takes its trigger along. The "12 s" is computed by the server from the stored start time on each fetch; the page counts nothing itself.

## With htmx + Hono: keep `text/event-stream` in Accept

The hono extension sets `Accept: application/json` for the Component routes it fetches. It must leave the channel's request alone, or keep `text/event-stream` in its Accept: Quarkus answers `GET /ui-events` with `406` otherwise ([Content: Envelopes](../choosing-server-push.md#content-envelopes)).

## Testing

With Playwright ([End-to-end testing](../e2e-testing/README.md)):

- **A second page sees a change**: open two pages, act on the first, and expect the second to show the change without a reload.
- **Pending turns finished**: make a reservation, expect "Waiting…", then the confirmed text, with no reload in between.
- **Catch-up**: block `/ui-events` with `page.route`, make a change through the API, unblock it, and expect the change once the channel reopens.
- **Dev reload** (dev mode only): change the bundle and expect the page to reload.

## htmx bugs

htmx 4.0.2 has two bugs that the prototypes ran into, collected in [htmx bugs found](../../upstream/htmx-bugs.md) with workarounds; neither affects the channel above:

1. `htmx.__HCON` is undefined in the dist build, so hx-multipart cannot parse JSON part headers (workaround: `htmx.__HCON ??= api.HCON` in an extension's `init`).
2. The hx-sse reconnect treats any `ok` response as a stream, so a login page answered with `200` makes it loop; the `401` from [Session expiry](quarkus.md#session-expiry) avoids that.

## Sources

- htmx 4.0.2 `dist/ext/hx-sse.js`: `htmx:sse:before:message`, `htmx:sse:after:connection`, `htmx:sse:error` with `{connection, error, status}`, its reconnect and `pauseOnBackground`.
- The prototypes listed in [Server push: Sources](README.md#sources); the extension as written on [prototype/session-expiry](https://github.com/svene/2026-12-06_tta/tree/prototype/session-expiry/prototypes/session-expiry) @ bbd3053, with the `401` reload moved into it from the page.
