# Server push carries signals, not content

When the server tells an open page that something changed, it sends a [UI event](../../GLOSSARY.md#ui): a name and, optionally, the id of the changed record in its data. The components that show the changed data fetch their [Component route](../../GLOSSARY.md#ui) again. The push never carries rendered HTML or [Envelopes](../../GLOSSARY.md#ui) to swap. A result that comes later, such as the confirmation of a reservation, is state: the server stores it first and then signals it. A record that waits for it is rendered as pending from stored state, and polls while it is pending ([Server push](../techniques/server-push/README.md)).

This is surprising because pushing the content is the obvious design, and both htmx 4 (hx-sse, hx-multipart) and Quarkus support it directly. The prototypes showed it works with both UI approaches ([#25](https://github.com/svene/2026-12-06_tta/issues/25), [#26](https://github.com/svene/2026-12-06_tta/issues/26)). It is hard to reverse because every component that shows pushed data, every Handler that finishes work later, and every page's channel is built around it.

What it buys:

- **It converges.** Every fetch reads the whole current state. A lost or duplicated signal costs at most one fetch, and a late one cannot put an older state on the page. Pushed content races the page's own fetches: an update that arrives after a newer fetch overwrites it, the ordering problem José Valim describes for SSE and WebSockets alike ([The ordering problem](../techniques/choosing-server-push.md#the-ordering-problem)).
- **It is simpler.** A channel with named events and a small extension, instead of rendering per message, targets in each message and rules for which update wins.
- **Security and tests stay with the Component route.** A pushed message carries no data beyond an id, so the channel needs no rendering for each connection's user and no authorisation per message.
- **Every UI approach works the same.** With htmx + Hono the browser has no templates to render pushed content outside a request; with [Hono in front](0006-hono-in-front.md) the Front server would have to render a stream, and the system has no templates either way.
- **Turbo 8 made the same move.** 37signals went from Turbo Streams, which push rendered content, to page refreshes: a record broadcasts "refresh", the page fetches itself again and morphs, and several refreshes collapse into the last one.

What it costs:

- a burst of fetches for each event, one per listening component on every open page, limited by `hx-sync="this:queue last"` and, where needed, `throttle:`;
- one round trip after each signal before the page changes;
- no token-by-token output or log tail on the channel: those need content pushed in order, scoped to one request, which stays a choice outside the Technique.

## Considered options

- **Rendered HTML pushed over SSE or a streamed multipart answer** (#25): htmx swaps it directly, but the server renders for each connection's user, the update races the page's own fetches, and a system without templates (htmx + Hono, Hono in front) cannot produce it.
- **Envelopes pushed and rendered by the UI** (#26): works through a hook in the hono extension and a rendering pass-through in the Front server, but has the same ordering problem and per-user rendering, and departs from the rule that only a Component route's answer is rendered.
- **Signals only** (chosen): see above.

Decided in [#31](https://github.com/svene/2026-12-06_tta/issues/31) on the wayfinder map [Server push](https://github.com/svene/2026-12-06_tta/issues/22). Sources: Hotwire, [Page refreshes](https://turbo.hotwired.dev/handbook/page_refreshes); 37signals, [A happier happy path in Turbo with morphing](https://dev.37signals.com/a-happier-happy-path-in-turbo-with-morphing/); turbo-rails, [Turbo::Broadcastable](https://rubydoc.info/github/hotwired/turbo-rails/Turbo/Broadcastable) (`broadcasts_refreshes`); José Valim, [WebSockets vs. SSE should be about ordering and correctness](https://dashbit.co/blog/websockets-vs-sse).
