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
| [Navigation](#navigation) | a pushed URL answers a full page | every Page URL answers the static shell, which fills itself from the address | a tie |
| [Version skew](#version-skew) | template and View model deploy together | an open page's old bundle meets the new View model; accepted, or fixed by a reload when the Bundle version changes | server |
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

Both need the same rules: `no-cache` or `private` on answers that depend on the user, `immutable` on assets at a versioned path, and `Vary: Accept` where one URL answers both JSON and HTML. The browser-rendered side, with the [Version skew](#version-skew) fix, serves its bundle at a hashed path, `immutable`, and the shell at every Page URL `no-cache`; the Scaffolder does not set these yet.

### Navigation

Back, forward, reload, bookmarks and shared links all need a URL that answers a whole page.

htmx 4 keeps no snapshot of the page. When the user goes back or forward to an entry it pushed (`hx-push-url`), it requests that URL again with `HX-History-Restore-Request: true` and swaps the answer into the `body` (`htmx.config.history`; a client-side cache is the opt-in `hx-history-cache` extension). Its docs: "If you push a URL into the history, you must be able to navigate to that URL and get a full page back!" A reload, a bookmark or a link in an email is a plain browser `GET` of the same URL, with no htmx involved.

- **Server-rendered:** a page URL answers the whole page to a plain `GET` and a fragment to an htmx request. One URL, two renderings, chosen by a request header.
- **Browser-rendered:** a page URL answers the static shell, the same file for every page, and the shell fills its main area from the address. A Component route URL is never pushed: it answers an Envelope, and a reload of it would show the raw JSON.

The browser-rendered side, as decided in the map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18):

- **The shell answers every [Page URL](../../../GLOSSARY.md#ui).** The server answers each Page URL of its [Page table](../../../GLOSSARY.md#ui) with the one static shell. A path that is no Page URL stays a real `404`; there is no catch-all answering `200`.
- **The shell fills the main area from `location.pathname`.** The bundle looks the path up in the Page table and puts one placeholder per Component route into the empty main area, each loading its route; it sets `document.title` from the table.
- **`/` answers a `302`** to the [Default page](../../../GLOSSARY.md#ui).
- **The [Menu](../../../GLOSSARY.md#ui) is links to Page URLs**, boosted by htmx (the default) or plain, as the project chooses ([htmx + Hono: Pages and navigation](../../techniques/htmx-hono/README.md#pages-and-navigation)).

```mermaid
sequenceDiagram
    participant B as browser
    participant S as server
    B->>S: GET /  (plain browser request)
    S-->>B: 302 Location: /orders  (the Default page)
    B->>S: GET /orders
    S-->>B: the static shell
    Note over B: the bundle fills #app from the Page table for /orders
    B->>S: GET /uiroute/OrderPage (htmx, hx-trigger="load")
    S-->>B: {route, vm} → template → swap
    B->>S: Menu link, boosted: GET /reservations (HX-Request-Type: full)
    S-->>B: the static shell; htmx pushes /reservations, swaps the body
    Note over B: the bundle fills #app for /reservations
    B->>S: back: GET /orders (HX-Request-Type: full, HX-History-Restore-Request: true)
    S-->>B: the static shell; swapped, filled for /orders
    B->>S: reload or bookmark: GET /orders (plain browser request)
    S-->>B: the static shell
```

What htmx 4 does, measured in the prototype for [#19](https://github.com/svene/2026-12-06_tta/issues/19) (htmx 4.0.2, Quarkus 3.40.1.2, Hono 5.0.1, Chromium through Playwright 1.65.1):

- A boosted click sends `HX-Request: true`, `HX-Boosted: true`, `HX-Request-Type: full` and `HX-Target: body`. htmx drops the answer's `<head>` but keeps its `<title>`, and swaps the `body`.
- The URL is pushed before the swapped body is processed (`htmx:before:swap`, then `htmx:after:history:push`, then `htmx:after:swap`), so the fill already sees the new path. htmx and the bundle do not run again; inline scripts in the `<body>` do, on every boosted swap.
- Back and forward re-fetch the pushed Page URL with `HX-Request-Type: full` and `HX-History-Restore-Request: true`, without `HX-Request` and without `HX-Boosted`, and swap the `body`. This works even for an entry first loaded as a plain page, because htmx stamps that entry with `replaceState`.
- Without boost, every case is a plain page load, and all are correct.

Two rules follow, for both sides. What must run once belongs in the `<head>` or the bundle, never inline in the `<body>`. A server treats a request without `HX-Request`, or with `HX-Request-Type: full`, as a request for the full page. [Hono in front](../../techniques/hono-in-front/README.md#page-or-fragment) already did; its Front server needed no change for boosted links.

The Scaffolder does not generate this yet ([svene/2026-11-29_tta-scaffolder#27](https://github.com/svene/2026-11-29_tta-scaffolder/issues/27)): its htmx-hono projects keep the address at `/` and swap static page fragments into the main area without pushing a URL.

### Version skew

After a deploy, a page that was already open keeps running its old code against the new server.

- **Server-rendered:** template and View model are rendered by the same, new server, so every fragment matches. Only the open page's htmx attributes can still name an old URL.
- **Browser-rendered:** the open page keeps its old bundle, with the old templates and the old generated types, while envelopes come from the new server. A renamed or removed field renders as `undefined`; a template that throws marks the element failed. The bundle's path (`/js/hono/hx-hono.js`) names no version, so a browser may even keep an old copy across a reload.

A project may accept this as a cost of browser rendering: the page is right again after the next reload. If it does not, the fix below is the documented way, decided in the map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18) ([#21](https://github.com/svene/2026-12-06_tta/issues/21)). It closes both halves: a reload or a new tab never gets a cached old bundle, and an open page notices a deploy. The Scaffolder does not generate it yet ([svene/2026-11-29_tta-scaffolder#27](https://github.com/svene/2026-11-29_tta-scaffolder/issues/27)).

- **The [Bundle version](../../../GLOSSARY.md#ui) is a content hash of the bundle**, made at build time. It changes exactly when the browser code changes: the templates, the generated types, the extension. It is not the release version and not a version of the View models: a release whose bundle is unchanged reloads nothing.
- **The bundle has a hashed path.** The bundler writes `hx-hono-<hash>.js`, and the build writes that name into the static shell. The server serves the hashed file `immutable` with a long `max-age`, and the shell, at every Page URL, `no-cache`. So a reload always gets the current shell, and the shell names the current bundle.
- **Every answer of the server carries the hash** in one response header, set in one place, such as `TTA-Bundle: <hash>`: Component routes and Actions alike. The extension compares it with the hash built into the bundle. The Envelope stays `{route, vm}`, so the glossary and the OpenAPI spec are untouched.
- **On a mismatch** a Component route's answer is not rendered; the page fully reloads its Page URL. An Action has already run: if its answer navigates (`HX-Redirect`, or `HX-Location`), the browser follows it as a full page load; otherwise the page reloads. Unsaved input elsewhere in the page is lost.
- **A loop guard**: the page reloads once per server hash, remembered in `sessionStorage`. A second mismatch for the same hash shows the error banner ("A new version is available; reload the page") and stops.

```mermaid
sequenceDiagram
    participant B as open page (bundle a1)
    participant S as server (after a deploy, bundle b2)
    B->>S: GET /uiroute/OrderList
    S-->>B: {route, vm}, TTA-Bundle: b2
    Note over B: b2 ≠ a1: not rendered; b2 not yet tried in sessionStorage
    B->>S: reload: GET /orders
    S-->>B: the shell (no-cache), naming hx-hono-b2.js
    B->>S: GET /js/hono/hx-hono-b2.js (immutable)
    Note over B: the page runs bundle b2
```

Rejected:

- a field in the Envelope: an Action answers `204` without one;
- the bundle sending its hash in a request header for the server to compare;
- polling, or a server-sent events connection in production, to announce a deploy;
- a "please reload" banner while the page goes on rendering with its old templates.

**The limit: rolling deploys.** With several instances behind a load balancer, a new shell may ask an old instance for a bundle it does not have, a `404`. The remedies are to keep older bundles served for a while, or sticky sessions. The Scaffolder runs one instance.

**In development** the dev reload stays ([htmx + Hono: The dev loop](../../techniques/htmx-hono/README.md#the-dev-loop)). The watch build uses the same hashed path and rewrites the shell on each build. If the Scaffolder finds that this does not work with the bundler's watch mode, development keeps the unhashed name, and its docs say so.

[Hono in front](../../techniques/hono-in-front/README.md#static-files) avoids the skew: its templates are deployed with the server.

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

Two costs of browser rendering needed a decision: navigation and version skew. The map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18) settled both: Page URLs answered by the static shell make navigation a tie, and version skew is either accepted or fixed by a reload when the Bundle version changes, which loses unsaved input and needs care with rolling deploys. The Scaffolder does not generate either yet ([svene/2026-11-29_tta-scaffolder#27](https://github.com/svene/2026-11-29_tta-scaffolder/issues/27)).

The umbrella project's [Variant-Comparison.md](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/blob/c936155/docs/Variant-Comparison.md) compares all its projects, and its "When each model makes sense" table says which suits which use case.

## Sources

- the [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/tree/c936155) @c936155: docs/Variants.md (the rendering approaches), docs/Variant-Comparison.md (the architecture trade-offs, "Net", "Low lock-in", "When each model makes sense").
- the hono repo @5b8da7f: [VARIANT-COMPARISON.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/VARIANT-COMPARISON.md) (server- vs browser-rendered).
- htmx 4.0.2: [Browser History Support](https://four.htmx.org/docs) and its migration notes, [`hx-push-url`](https://four.htmx.org/reference/attributes/hx-push-url), [`HX-History-Restore-Request`](https://four.htmx.org/reference/headers/HX-History-Restore-Request), [`hx-history-cache`](https://four.htmx.org/extensions/hx-history-cache).
- the map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18) (2026-12-12) and its tickets [#20](https://github.com/svene/2026-12-06_tta/issues/20) (Page URLs), [#19](https://github.com/svene/2026-12-06_tta/issues/19) (which URL htmx 4 re-fetches; prototype on branch `prototype/page-urls`, `prototypes/page-urls/FINDINGS.md`), [#21](https://github.com/svene/2026-12-06_tta/issues/21) (version skew).
- [JTE](https://jte.gg/); [Qute: type-safe templates](https://quarkus.io/guides/qute-reference#typesafe_templates).
