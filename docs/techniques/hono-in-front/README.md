# Hono in front

A [Technique](../../../GLOSSARY.md#the-architecture): the browser side of [HTTP with JSON view models](../../technologies/http-json-vm/README.md), rendered on a [Front server](../../../GLOSSARY.md#ui). The Front server is a Hono process in front of the system's own server: it fetches each [Envelope](../../../GLOSSARY.md#ui), renders it with the same Hono `html` templates [htmx + Hono](../htmx-hono/README.md) runs in the browser, and answers HTML. The browser gets server-rendered HTML; the system's server still answers only JSON.

The wire between the Front server and the system's server is the Technology's, unchanged: Component routes, Actions, `204` + `HX-Trigger`, problem details, and the names generated from Java. This page covers what the Front server adds. How Quarkus and Maven realise it: [Hono in front of Quarkus](../../technologies/hono-quarkus/README.md). Why a second runtime: [ADR 0006](../../adr/0006-hono-in-front.md).

## What it is

A request flows browser → Front server → system's server. The browser talks to one origin only, the Front server; the system's server is not reachable from outside.

```mermaid
sequenceDiagram
    participant B as browser (htmx)
    participant F as Front server (Hono)
    participant S as system's server
    B->>F: GET /reservations (a Page URL)
    F->>S: GET /uiroute/ReservationPage
    S-->>F: {route, vm}
    Note over F: render(route, vm); full page or fragment
    F-->>B: HTML
    B->>F: POST /reservations (an Action)
    F->>S: POST /reservations (passed through)
    S-->>F: 204, HX-Trigger: ReservationAccepted
    F-->>B: 204, HX-Trigger: ReservationAccepted
    B->>F: GET /uiroute/ReservationList (the UI event re-fetches)
    F->>S: GET /uiroute/ReservationList
    S-->>F: {route, vm}
    F-->>B: HTML fragment
```

The Front server has three generic handlers and no code per route:

| Handler | Request | What it answers |
|---|---|---|
| Component route | `GET /uiroute/:name` | the Envelope of the system's server, rendered: an HTML fragment |
| [Page URL](../../../GLOSSARY.md#ui) | `GET` of a path in the [Page table](../../../GLOSSARY.md#ui) | the page's Component routes, fetched and rendered: a full page in the shell, or only the fragment for a partial htmx request |
| pass-through | everything else: Actions, other HTTP APIs, login | the answer of the system's server, unchanged |

Besides these it serves the static files: the shell's stylesheet, htmx and the small browser bundle.

**The Page table** maps each Page URL to the Component routes, with their queries, whose Envelopes make up the page, in order. The system owns it, as it owns the route names: it is declared in the system's language and generated into TypeScript, so a page that names an unknown route breaks the type check.

**The browser** keeps htmx, the [Form problems extension](../../../GLOSSARY.md#validation) and the error banner. The htmx + Hono extension shrinks to its error rules: it renders nothing, so it has no templates, no route table and no `Accept` rewrite.

## Where it sits in TTA

The Front server is a module of the same repo and the same build, but it is not a [Technology module](../../../GLOSSARY.md#structure): it holds no Receiver and calls no Handler. It is a client of the system's inbound module for HTTP with JSON view models, which stays as it is. It is deployed with the system, always as the same version.

- **The system's inbound module** (`inbound-http-json-vm`) keeps the View models, the Component routes, the Actions and the generated TypeScript names. The templates stay there, next to their View models, in their feature slices; the Front server imports them.
- **The Front server module** holds the three handlers, the shell, the Page table's lookup, the static files and the browser bundle's entry.
- **The core** and the outbound modules do not change.

The browser now speaks HTTP with HTML to the Front server, and the Front server speaks HTTP with JSON view models to the system.

## Rules

### URLs

- **Java owns the names.** The route names and the Page URLs are declared on the system's side and generated into TypeScript. The Front server holds no literal route name or Page URL. With an OpenAPI spec of the view models, the spec owns the route names and the Page URLs the system redirects to, and the Page table is TypeScript in the system's UI module, typed against the spec ([HTTP JSON view models with OpenAPI: With hono-in-front](../../technologies/http-json-vm/openapi.md#with-hono-in-front)).
- **A Page URL is a plain path** (`/restaurant`, `/kitchen`), never `/uiroute/…`. It may share its path with an Action: the Page URL is a `GET`, the Action a `POST`, and the pass-through takes what the Page table does not match.
- **A link to another page is a real link to its Page URL**, in a template as in the Menu: `<a href="/reservations/list">`, never `hx-get` with `hx-push-url`. htmx pushes Page URLs only: a Component route's URL answers a fragment, so pushing one breaks back, reload and bookmarks.
- **The first entry of the Page table is the [Default page](../../../GLOSSARY.md#ui).** The Front server answers `/` with a `302` to its Page URL. An empty Page table fails the boot.
- **The [Menu](../../../GLOSSARY.md#ui) is drawn from the Page table**, in its order, by the shell: an entry per page, each a real link, `<a class="navbar-item" href="<Page URL>">`. A new page gets its entry without a template change.
- **Whether htmx loads the Menu's links is the project's switch, on by default**, as with htmx + Hono: `hx-boost:inherited="true"` on the `<nav>`, or nothing. Plain `hx-boost="true"` boosts nothing in htmx 4, silently: inheritance is explicit there. Boosted is smoother: htmx does not load again, and it swaps the `body` with the full page it gets back, its title included. Real links are simplest: back and forward never depend on htmx's history restore. Either way the Front server needs no change: a boosted request is `full` ([Page or fragment](#page-or-fragment)). The Scaffolder generates the boosted form since 1.4.0. Decided in the map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18), which rejected a client-side router (`pushState`/`popstate`).
- **What must run once belongs in the `<head>` or the bundle**, never inline in the `<body>`: a boosted swap replaces the `body` and runs its inline scripts again.
- **The Push channel's element has an `id` and `hx-preserve`**, so it stays, and its stream with it, when a boosted swap or a history restore replaces the `body` ([The channel](../server-push/htmx.md#the-channel)).

### Page or fragment

A Page URL answers a fragment only when both hold:

- `HX-Request: true`, and
- `HX-Request-Type` is not `full`.

Every other request gets the full page: a plain browser request (a reload, a bookmark, a link in an email), and htmx's own history restore. The answer carries `Vary: HX-Request, HX-Request-Type`. With [i18n](../i18n/README.md) the page also depends on the user's language: `Vary` adds `Cookie, Accept-Language`, and the answer is `Cache-Control: private`. A `/uiroute` answer carries `Vary: Cookie, Accept-Language`.

The second header matters. On back or forward, htmx 4 re-fetches the pushed Page URL with `HX-History-Restore-Request: true` and `HX-Request-Type: full`, and swaps the answer into the whole `body` (htmx 4.0.2, `#restoreHistory`). In htmx 4.0.2 that request carries no `HX-Request` at all, so a rule keyed on `HX-Request` alone works only by accident. A request that targets the `body` is `full` as well: a boosted link sends `HX-Request: true`, `HX-Boosted: true`, `HX-Request-Type: full` and `HX-Target: body`, and gets the full page (prototype for [#19](https://github.com/svene/2026-12-06_tta/issues/19)).

### Rendering

- **`html` escapes**; `raw()` is never used on View model data.
- **A render error is Front server HTML** with status `500`: the banner's text in the page or the fragment, never a stack trace.
- **Text is translated here**, with [i18n](../i18n/README.md): the templates' texts, the Page's title and the Menu, in the language of the request. The system's server sends codes and data.
- **A failed Component route** keeps its status. A redirect, a `401` or a `403` is passed through as the system answered it and never rendered as a page. Any other non-`200` becomes Front server HTML with the upstream status.
- **Render results are told apart by a tag, not by type.** A Hono server on Node replaces the global `Response` (`@hono/node-server`), so a `fetch` result is not an `instanceof Response`. A check on the type turns the system's `401` into a `200` page reading `[object Response]`. Return `{html} | {upstream}` instead.

### Pass-through

The Front server is stateless and passes requests and answers on unchanged, with [one exception](#the-one-exception-text-in-problem-details):

- **Request headers** go on as they came, `Cookie` and `Authorization` included, minus `Host`, `Connection`, `Forwarded` and every `X-Forwarded-*` the client sent. The Front server sets fresh ones: `X-Forwarded-Host` and `X-Forwarded-Proto` from the request it received, `X-Forwarded-For` from the socket's address. Behind an Ingress that ends TLS, two of them come from the Ingress instead ([Behind an Ingress that ends TLS](#behind-an-ingress-that-ends-tls)).
- **Request bodies** are streamed (on Node, `fetch` needs `duplex: "half"`).
- **Redirects are not followed** (`redirect: "manual"`): a `302` and its `Location` reach the browser.
- **Answers** go back with their status and headers, `Set-Cookie` (each one separately), `Location`, `HX-Trigger` and `application/problem+json` included, minus the hop-by-hop headers. `fetch` decodes a compressed body, so `Content-Encoding` and `Content-Length` are dropped as well.

#### The one exception: text in problem details

With [i18n](../i18n/README.md) the Front server changes an `application/problem+json` answer on its way through: it adds the translated text to each violation, as the member `text` next to the code and its parameters, and to a Business rule's problem, whose Problem type is its code. The longer body goes without a `Content-Length`, which the pass-through drops anyway. Nothing else in the answer changes, and no other answer does. So the Form problems extension in the browser only shows text, as it does with htmx + Hono, and the browser needs no [Message catalog](../../../GLOSSARY.md#messages).

### Security

Security stays in the system's server; the Front server makes no decision of its own.

- **The system authenticates and authorises.** It sees the user's cookie or token, because the Front server passes it on. The system trusts no identity header from the Front server.
- **The system trusts the forwarded headers only from the Front server.** It builds redirects from `X-Forwarded-Host`, so a client that could reach it directly could forge the host of its `Location`. It listens only where the Front server can reach it (the pod's `localhost`), or names the Front server as its only trusted proxy, or both.
- **CSRF** is the system's to check. Browser, Front server and system are one origin; session cookies are `SameSite`.
- **A `401` or `403` is never rendered** (see [Rendering](#rendering)).

### Behind an Ingress that ends TLS

The Ingress speaks `https` with the browser and `http` with the Front server. Left alone, the system then sees `http` and the Ingress's address: its redirects name `http`, and a cookie that is `Secure` only over `https` loses the attribute. The Front server is therefore told which proxies to trust, by address or range. By default it trusts none.

When the request's socket belongs to a trusted proxy:

| Header to the system | Value |
|---|---|
| `X-Forwarded-Proto` | the one received, else the request's own scheme |
| `X-Forwarded-Host` | always from `Host`; the one received is dropped |
| `X-Forwarded-For` | one address: the rightmost one received that is not a trusted proxy, else the socket's address |
| `Forwarded`, other `X-Forwarded-*` | dropped |

From any other address the headers are dropped and set fresh, as without the setting.

- **Trust the Ingress's address, or the narrowest range that holds it.** Whoever sends from a trusted address can forge the scheme and the client's address. With the cluster's whole pod range trusted, that is every pod in it. It can also be a client outside, where the cluster replaces its address with one from that range before the Ingress sees it.
- **One address, the rightmost untrusted one.** A proxy appends the address it saw, so entries further left are the client's own claim. A system that takes the leftmost entry of a list would believe that claim.
- **The Ingress sends `X-Forwarded-Proto` and `X-Forwarded-For`, and leaves `Host` as it is.** An Ingress that rewrites `Host` is not supported: the system would build its redirects for the rewritten host.

### In the browser

- **The extension keeps its error rules** from [htmx + Hono: The extension](../htmx-hono/README.md#the-extension): no swap of a `5xx` or of problem details, the per-element banner, and a form's problems left to the Form problems extension.
- **It never swaps or pushes a `401` or `403`.** htmx 4 would swap the system's plain-text `403` into the target and push its URL. On a `401` the extension loads the requested URL as a full page, so the system's login flow takes over; on a `403` it shows the banner and the URL stays. The Front server does not rewrite either into `HX-Redirect`.
- **Nothing renders in the browser.** No templates, no `render`, no route table in the bundle, and with [i18n](../i18n/README.md) no Message catalog.
- **The banner's texts are already in the page.** One of them is shown when the server cannot be reached, so the Front server renders them, translated, into the page ([how](../../technologies/hono-quarkus/README.md#the-browsers-own-texts)).

### Static files

- **The Front server serves them; the system serves none of the UI's.**
- **At a path that names the build**: `/assets/<version>/…`, with `Cache-Control: public, max-age=31536000, immutable`. The version comes from the build (its version or a content hash), and the shell links only that path.

Version skew ([compared with server-rendered HTML](../../technologies/http-json-vm/compared-with-server-html.md#version-skew)) does not arise: the templates run on the Front server, deployed with the system as one version, and the browser's code is cached under its build's path. The Envelope carries no version.

### Deployment

- **One unit.** The Front server and the system are built together and deployed together. On Kubernetes, one pod with two containers: the Front server on the public port, the system on the pod's `localhost`, each with its own readiness probe. The system's probe goes through the Front server, since nothing outside the pod reaches the system directly.
- **Development** runs two local processes, the system's dev mode and the Front server in watch mode, with the same proxy configuration as in production.

## Applying it to a new feature

The system's side first, as for htmx + Hono: the View models, the routes and the Receivers ([HTTP with JSON view models: Applying it to a new feature](../../technologies/http-json-vm/README.md#applying-it-to-a-new-feature)), and the templates and route table ([htmx + Hono: Applying it to a new feature](../htmx-hono/README.md#applying-it-to-a-new-feature), steps 1–3). Then:

1. **Page URLs.** One entry per page the user can navigate to, on the system's side: its path and its Component routes. Build once, so the Page table is generated. With OpenAPI: an entry in `pages.ts`.
2. **Navigation.** The Menu gets the page's entry, a link to its Page URL, from the Page table. Put the entry first only if the page becomes the Default page. A link from another page's template: `<a href="<Page URL>">`.
3. **Build.** The type check fails until every page names known routes.

The Front server's code does not change.

## Testing

Four layers:

- **The type check.** `tsc --noEmit`, in the build and in watch mode: the Front server runs its TypeScript without a type check of its own.
- **The wire**, on the system's side, without the Front server ([HTTP with JSON view models: Testing](../../technologies/http-json-vm/README.md#testing)).
- **The Front server**, against a stub of the system:
  - the pass-through is verbatim: status, `Set-Cookie`, `Location`, `HX-Trigger`, problem details;
  - the client's `X-Forwarded-*` and `Forwarded` are dropped, and fresh ones are set;
  - behind a trusted proxy, its scheme and the client's address are passed on, and a forged address or host is not;
  - the page-or-fragment rule, `Vary` included;
  - with i18n: `Accept-Language` and the cookie choose the language, `Vary` and `<html lang>` follow, the banner's texts are in the page, and problem details gain the member `text` and nothing else;
  - a `401` or `403` from the system is passed through, not rendered as a `200` (the `instanceof Response` trap).
- **End to end** ([End-to-end testing](../e2e-testing/README.md)), through the Front server. The htmx + Hono specs run unchanged apart from their start URL. Add a spec for back, forward and reload on pushed Page URLs, through the Menu's links, and one for the `401`/`403` rule in the browser.

## Trade-offs

- **A second runtime.** The build installs Node, the deployment runs a second process, and a request makes two hops. In exchange the browser gets server-rendered HTML ([ADR 0006](../../adr/0006-hono-in-front.md)).
- **Server-rendered HTML, same templates.** Navigation, first paint, a page without JavaScript and data exposure behave as with any server rendering; the templates stay TypeScript, typed by the Java View model. The axes: [compared with server-rendered HTML](../../technologies/http-json-vm/compared-with-server-html.md).
- **In front or behind.** With [Hono behind](../hono-behind/README.md) the system calls Hono for its HTML. Its Receivers still answer JSON, but the system assembles the pages and answers HTML through a filter. In front, the system stays a JSON service and nearly unchanged; the price is a proxy in the path of every request, which must get the pass-through right.
- **The system's server stays unchanged.** Its JSON API, its tests and an OpenAPI spec of it hold as they are. The Page table is the one new thing it declares.
- **Generic handlers, not code per route.** The prototype's Front server was about 140 lines without comments, and adding a page changes none of them.
- **The pass-through is not strictly verbatim.** Besides [the text in problem details](#the-one-exception-text-in-problem-details), `@hono/node-server` sets `Content-Type: text/plain` on an answer that has none, a `204` or `302` included. htmx ignores it. Avoiding it means writing the pass-through with Node's `http` module.
- **The dev loop.** A template change restarts the Front server in about 250 ms; requests during the restart are refused. The browser does not reload by itself: in development the Front server adds a reload event to the Push channel it passes through. A View model change still waits for the system's build to regenerate the TypeScript types.
- **htmx + Hono stays** a Technique of its own, for a team that wants a plain JSON server and one runtime and accepts the costs of rendering in the browser. When each approach fits: [Choosing a UI approach](../choosing-a-ui.md).

## Sources

- The hono-in-front prototype (2026-12-10, a throwaway project from the tta Scaffolder 0.11.0 with htmx-hono, validation and playwright; htmx 4.0.2, hono 4.13.19 with `@hono/node-server`, Node 26.2.0, Chromium; the pass-through, the specific routes before it, `hono/html` escaping and `serve` re-checked on hono 5.0.1 with `@hono/node-server` 2.1.11): the three handlers, the fragment rule, the history-restore headers, the pass-through and its traps, the forwarded headers, the `401`/`403` behaviour in htmx, the versioned static files, the dev loop and the end-to-end specs through Hono.
- The tta Scaffolder's `--hono-in-front` ([svene/2026-11-29_tta-scaffolder#15](https://github.com/svene/2026-11-29_tta-scaffolder/pull/15), 2026-12-11; hono 5.0.1): the Page table from Java with its boot check, the Front server's own tests against a stub upstream, a live reload in development, and `quarkus:dev` behind the Front server.
- [svene/2026-11-29_tta-scaffolder#19](https://github.com/svene/2026-11-29_tta-scaffolder/pull/19) (2026-12-11): the Default page with the `302` from `/`, and the Menu drawn from the Page table.
- [svene/2026-11-29_tta-scaffolder#62](https://github.com/svene/2026-11-29_tta-scaffolder/pull/62) (2026-12-16, released in 1.4.0): the Menu as boosted links, the Front server unchanged, and the Push channel preserved across navigation.
- [svene/2026-11-29_tta-scaffolder#69](https://github.com/svene/2026-11-29_tta-scaffolder/pull/69) (2026-12-17, released in 1.8.0): the trusted proxies, answering [#48](https://github.com/svene/2026-12-06_tta/issues/48); prototype on the branch `prototype/forwarded-tls` ([findings](https://github.com/svene/2026-12-06_tta/blob/prototype/forwarded-tls/prototypes/forwarded-tls/FINDINGS.md)).
- The design was settled by grilling on 2026-12-10, recorded in [FOLLOW-UPS](../../../FOLLOW-UPS.md) (commit d830678).
- htmx 4.0.2, `htmx.js`: `#restoreHistory` (the history-restore request's headers and swap).
- The map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18) (2026-12-12) and its prototype for [#19](https://github.com/svene/2026-12-06_tta/issues/19) (branch `prototype/page-urls`, `prototypes/page-urls/FINDINGS.md`; htmx 4.0.2, Hono 5.0.1): the Menu as links with `hx-boost:inherited="true"`, the boosted request's headers, the Front server unchanged, inline `<body>` scripts re-run.
- The [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/tree/c936155) @c936155: docs/Variants.md and docs/History.md (Hono templates in a second process, behind the Java application).
