# HTTP with JSON view models compared with server-rendered HTML

What a browser UI gains and loses when the server answers [View models](../../../GLOSSARY.md#ui) as JSON and the browser renders them ([HTTP with JSON view models](README.md), rendered by [htmx + Hono](../../techniques/htmx-hono/README.md)), compared with a server that renders the HTML itself and htmx swaps it.

## What it is

Both sides build the same kind of htmx application: htmx makes the requests and swaps HTML; [Actions](../../../GLOSSARY.md#ui) and [UI events](../../../GLOSSARY.md#ui) work the same way. They differ in where a template runs:

- **Browser-rendered** (this Technology): a [Component route](../../../GLOSSARY.md#ui) answers an [Envelope](../../../GLOSSARY.md#ui); a Hono `html` template in the browser bundle turns it into HTML.
- **Server-rendered**: the same URL answers an HTML fragment, rendered by a template on the server. The [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/tree/c936155) built it three ways:
  - a Java template engine: JTE, JTE with View Components, Thymeleaf (Spring Boot) and Qute (Quarkus);
  - Hono templates in a second process: the Java application calls a separate Hono service over HTTP for the HTML (Hono behind the application);
  - Hono templates inside the JVM: GraalVM polyglot runs the same `html` templates in one process. The hono repo's upstream variant did this, in a pool of GraalVM JavaScript contexts.

None of these is a TTA Technique yet, but each would fit: only the inbound HTTP Receivers and their Technology change; the core and the outbound modules do not. A fourth way, [Hono in front](../../techniques/hono-in-front/README.md), renders the same templates on a [Front server](../../../GLOSSARY.md#ui) in front of the system, which keeps answering Envelopes. It is server-rendered on every axis below except [Server and build](#server-and-build), where it adds Node to production as well. All five approaches, with deployment, security and the team's skills, and when each one fits: [Choosing a UI approach](../../techniques/choosing-a-ui.md).

## Compared, axis by axis

| Axis | Server-rendered | Browser-rendered | Who wins |
|---|---|---|---|
| [HTTP caching](#http-caching) | the same rules | the same rules; templates cached once, smaller answers | browser, slightly |
| [Navigation](#navigation) | a pushed URL answers a full page | a pushed `/uiroute/…` answers JSON; not solved yet | server |
| [Version skew](#version-skew) | template and View model deploy together | an open page's old bundle meets the new View model; not solved yet | server |
| [First paint](#first-paint) | one response | shell, then bundle, then envelope | server |
| [Without JavaScript](#without-javascript) | pages read and are indexable; changes still need htmx | blank | server |
| [Data exposure](#data-exposure) | only what is rendered | the whole View model | server |
| [Typing](#typing) | JTE, Qute checked at build; Thymeleaf at runtime | TypeScript checked against the Java View model | browser, or a tie with JTE and Qute |
| [Testing and contracts](#testing-and-contracts) | assert on HTML | assert on JSON; OpenAPI and the Contract test apply | browser |
| [Server and build](#server-and-build) | a template engine on the server | plain JDK; Node in the build | depends |
| [Template syntax](#template-syntax) | the engine's own language | TypeScript template literals | a matter of taste |

### HTTP caching

Nothing is lost by sending JSON. Browser and proxy caches key on the method, the URL and the headers named in `Vary`, and they obey `Cache-Control`; the content type plays no part. An envelope caches exactly as an HTML fragment would.

The browser-rendered side gains a little: the templates are in the bundle, fetched and cached once, not repeated as markup in every answer; an envelope carries only data, so it is smaller; and the server renders nothing.

Neither side sets cache headers yet. Both would need the same rules: `no-cache` or `private` on answers that depend on the user, `immutable` on assets at a versioned path, and `Vary: Accept` where one URL answers both JSON and HTML.

### Navigation

Back, forward, reload, bookmarks and shared links all need a URL that answers a whole page.

htmx 4 keeps no snapshot of the page. When the user goes back or forward to an entry it pushed (`hx-push-url`), it requests that URL again with `HX-History-Restore-Request: true` and swaps the answer into the `body` (`htmx.config.history`; a client-side cache is the opt-in `hx-history-cache` extension). Its docs: "If you push a URL into the history, you must be able to navigate to that URL and get a full page back!" A reload, a bookmark or a link in an email is a plain browser `GET` of the same URL, with no htmx involved.

- **Server-rendered:** a page URL answers the whole page to a plain `GET` and a fragment to an htmx request. One URL, two renderings, chosen by a request header.
- **Browser-rendered:** a link to a page route with `hx-push-url="true"` pushes `/uiroute/XPage`. Going back fetches it again and gets an envelope, not a page; whether the extension renders it, and what replacing the whole `body` (the shell's `#app` and `#error-banner` with it) does, is untested. A reload shows the raw JSON.

```mermaid
sequenceDiagram
    participant B as browser
    participant S as server
    B->>S: GET /  (the static shell)
    B->>S: GET /uiroute/OrderPage (htmx, hx-push-url="true")
    S-->>B: {route, vm} → template → swap
    Note over B: address bar: /uiroute/OrderPage
    B->>S: reload: GET /uiroute/OrderPage (plain browser request)
    S-->>B: {route, vm}: shown as raw JSON
```

The browser-rendered side needs page URLs that the shell answers, the shell then fetching the matching Component route, and htmx pushing the page URL instead of the route's (`hx-push-url="/orders"`). Which URL htmx fetches on back or forward when the pushed one differs from the requested one is not documented; test it. Until this is settled, do not push Component route URLs. It is open: [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18). [Hono in front](../../techniques/hono-in-front/README.md#page-or-fragment) settles it for itself, and its prototype answered the question: htmx 4 re-fetches the pushed URL, as a `full` request without `HX-Request`.

### Version skew

After a deploy, a page that was already open keeps running its old code against the new server.

- **Server-rendered:** template and View model are rendered by the same, new server, so every fragment matches. Only the open page's htmx attributes can still name an old URL.
- **Browser-rendered:** the open page keeps its old bundle, with the old templates and the old generated types, while envelopes come from the new server. A renamed or removed field renders as `undefined`; a template that throws marks the element failed. The bundle's path (`/js/hono/hx-hono.js`) names no version, so a browser may even keep an old copy across a reload.

The usual fixes are a versioned bundle path, and a version on every envelope that the extension compares with its own, reloading the page when they differ. It is open: [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18). [Hono in front](../../techniques/hono-in-front/README.md#static-files) avoids it: its templates are deployed with the server.

### First paint

- **Server-rendered:** the first answer is the whole page. The hono repo's upstream variant answered `GET /` with a `303` to `/uiroute/Page`, rendered on the server.
- **Browser-rendered:** `GET /` serves the static shell; the shell loads htmx and the bundle; only then does it fetch the start page's envelope. Three round trips, one after another, and the area flashes empty until the last one returns. Inlining the first envelope into the shell on the server would save the last trip ([What it is](README.md#what-it-is)).

### Without JavaScript

- **Server-rendered:** every URL answers HTML, so pages can be read without JavaScript, links (made with `hx-boost`) degrade to full page loads, and search engines can index them. Changes do not degrade: an Action answers `204` and a UI event, which only htmx turns into a new page, so a form that changes something still needs JavaScript.
- **Browser-rendered:** without JavaScript the shell stays empty, and a search engine sees no content.

For an application's own UI behind a login this rarely matters; for public pages it does.

### Data exposure

- **Server-rendered:** the View model stays on the server; the browser sees only what a template rendered.
- **Browser-rendered:** the whole View model reaches the browser and is readable in its developer tools, including fields no template shows. So a View model holds only what its user may see.

### Typing

- **Browser-rendered:** a template is TypeScript, `(vm: XVM) => html\`…\``, typed by types generated from the Java View model. A renamed field breaks `tsc` in the build ([What enforces them](README.md#what-enforces-them)).
- **Server-rendered:** it depends on the engine. JTE compiles its templates to Java, so the compiler checks them. Qute's type-safe templates are checked during the build. Thymeleaf evaluates its expressions at runtime only, so a renamed field shows up when the page is rendered.

### Testing and contracts

- **Browser-rendered:** every answer is JSON, so the wire is tested on the server without a browser: each route's envelope, each Action's `204` and event ([Testing](README.md#testing)). The Component routes can go into an OpenAPI spec and the Contract test ([HTTP JSON view models with OpenAPI](openapi.md)). Templates run only in a browser, so they are covered by [end-to-end tests](../../techniques/e2e-testing/README.md).
- **Server-rendered:** a template can be rendered in a server test with a given View model, but the assertions are on HTML: selectors or text. An OpenAPI spec says little about an HTML fragment.

### Server and build

- **Browser-rendered:** the server serves only JSON and static files: no template engine, a plain JDK, the easiest native image. The Maven build gains a Node toolchain for the type check and the bundle.
- **Server-rendered:** a template engine runs on the server. JTE and Qute run on a plain JDK and in a native image. Hono templates inside the JVM need a GraalVM JDK, the polyglot dependencies and a context pool; in a second process, a Node or Bun service to deploy and call.

The Hono variants share their templates and View models, so moving between browser, second process and GraalVM means swapping only the glue.

### Template syntax

Hono templates are TypeScript template literals: `${…}` for a value, `.map(…)` for a list, a plain function for a component; nothing to learn beyond TypeScript. A Java engine has its own expression and loop syntax, and its own editor support.

## Trade-offs

Neither side is the clear winner. Browser rendering loses nothing in HTTP caching, and it wins on typing (where the engine is Thymeleaf), wire tests and contracts, the lean server and the template syntax. Server rendering wins on first paint, reading without JavaScript, and keeping the View model on the server; where the UI is behind a login and the View models hold only what the user may see, those weigh little.

Two costs of browser rendering are real and not solved yet: navigation and version skew. Both have known fixes, and both are open in the map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18). Navigation is settled before the Scaffolder combines htmx-hono with OpenAPI.

The umbrella project's [Variant-Comparison.md](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/blob/c936155/docs/Variant-Comparison.md) compares all its projects, and its "When each model makes sense" table says which suits which use case.

## Sources

- the [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/tree/c936155) @c936155: docs/Variants.md (the rendering approaches), docs/Variant-Comparison.md (the architecture trade-offs, "Net", "Low lock-in", "When each model makes sense").
- the hono repo @5b8da7f: [VARIANT-COMPARISON.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/VARIANT-COMPARISON.md) (server- vs browser-rendered).
- htmx 4.0.2: [Browser History Support](https://four.htmx.org/docs) and its migration notes, [`hx-push-url`](https://four.htmx.org/reference/attributes/hx-push-url), [`HX-History-Restore-Request`](https://four.htmx.org/reference/headers/HX-History-Restore-Request), [`hx-history-cache`](https://four.htmx.org/extensions/hx-history-cache).
- [JTE](https://jte.gg/); [Qute: type-safe templates](https://quarkus.io/guides/qute-reference#typesafe_templates).
