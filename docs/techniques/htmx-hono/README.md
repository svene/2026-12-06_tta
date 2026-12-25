# htmx + Hono

A [Technique](../../../GLOSSARY.md#the-architecture): the browser side of [HTTP with JSON view models](../../technologies/http-json-vm/README.md). htmx makes the requests and swaps the HTML; a small htmx extension turns each [Envelope](../../../GLOSSARY.md#ui) into HTML first, by running a Hono `html` template in the browser. No HTML is rendered on the server.

The wire (Component routes, Actions, `204` + `HX-Trigger`, problem details for errors) and the names generated from Java (`vm-types.d.ts`, `web-api.ts`, `nameUrl`, `eventName`, the `satisfies` check) belong to the Technology. This page covers what runs in the browser: the extension, the templates, the bundle, styling and the dev loop. How Quarkus and Maven realise it: [htmx + Hono with Quarkus](quarkus.md).

## What it is

Five pieces, all TypeScript, built into one browser bundle:

| Piece | What it does |
|---|---|
| the `hono` extension | an htmx 4 extension; after each request it replaces a JSON envelope's text with the HTML of its template |
| `render` | looks up the template for `route`, runs it on `vm`, and turns the result into a string; the only place that stringifies |
| the route table | `routes`: one entry per [Component route](../../../GLOSSARY.md#ui), its URL and its template; checked against the generated route names |
| the templates | one function per route, `(vm: XVM) => html\`…\``, in the feature next to its View model |
| the [Page table](../../../GLOSSARY.md#ui) | `pages`: one entry per [Page URL](../../../GLOSSARY.md#ui), the page's title and its Component routes, in order; the `page-table` extension fills the shell's main area and the [Menu](../../../GLOSSARY.md#ui) from it ([Pages and navigation](#pages-and-navigation)) |

The extension hooks into a request at four points:

```mermaid
sequenceDiagram
    participant E as element (hx-get / hx-post)
    participant X as hono extension
    participant S as server
    E->>X: htmx_config_request
    Note over X: Accept: application/json, text/html;q=0.9
    X->>S: request
    S-->>X: response
    Note over X: htmx_before_response: another TTA-Bundle than its own? reload the page, nothing below runs
    Note over X: htmx_after_request
    alt status ≥ 500, or application/problem+json
        X-->>E: no swap; show #error-banner (a form's problems: left to the form-problems extension)
    else JSON with a string "route"
        Note over X: ctx.text = render(routes, route, vm)
        X-->>E: htmx swaps the HTML
    else anything else (204, HTML, other JSON)
        X-->>E: left to htmx as it is
    end
    Note over X: htmx_error (server unreachable, a hook threw): show #error-banner
```

1. **`init`** adds `"5xx"` to `htmx.config.noSwap`. A `5xx` body is an error page or [Problem details](../../../GLOSSARY.md#http-errors), not a fragment.
2. **`htmx_config_request`** sets `Accept: application/json, text/html;q=0.9`. htmx 4 asks for `text/html` by itself; the envelopes are JSON, and HTML stays acceptable for error pages and redirects.
3. **`htmx_before_response`** compares the answer's `TTA-Bundle` header with the bundle's own hash. If they differ, nothing of the answer is used and the page loads the new version ([Version skew](#version-skew)).
4. **`htmx_after_request`**, in this order:
   - status ≥ 500: mark the element failed ("Server error (status). Please try again.") and stop;
   - content type `application/problem+json` (a `404` or `405`, say): stop the swap, mark the element failed ("Request failed (status). Please try again.") and stop. htmx 4 swaps `4xx` responses, so without this rule the problem's JSON would land in the page. The banner never shows the problem's `detail`. When the request came from a form, the swap is stopped but the element is not marked failed: the [Form problems extension](../../../GLOSSARY.md#validation) shows the problem at the form ([HTTP JSON view models with validation](../../technologies/http-json-vm/validation.md#the-extension));
   - otherwise mark the element succeeded;
   - no body, or a content type other than `application/json`: leave it alone;
   - parse the JSON; if `route` is not a string, it is JSON but not an envelope: leave it alone;
   - replace `ctx.text` with `render(routes, route, vm)`. htmx then swaps it as if the server had sent the HTML.
5. **`htmx_error`** marks the element failed ("Something went wrong. Please try again."): the server is unreachable, or a hook threw (a template on an unexpected view model, say).

**The error banner.** `#error-banner` in the static shell is shown while the last request of some element still in the page failed. Failures are tracked per element, in a set, not per request: one event can start several requests (an `HX-Trigger` re-fetches several components) in any order, and one succeeding must not hide another's failure. A success removes its element, and elements no longer in the page are dropped; the banner hides only when the set is empty.

**`render`.** A template returns Hono's `HtmlResult`: a boxed `HtmlEscapedString`, possibly a Promise. `String(…)` runs Hono's stringify phase and yields the primitive string htmx needs. An unknown route renders `<div class="route-not-found">Route '<name>' not found</div>`; with the route names checked against Java, it should not happen.

**The route table** maps each route name to `{url, render}`: `url` builds the route's URL (`nameUrl("ReservationForm")`, or `nameIdUrl` with an `?id=` parameter); `render` is the template. Each feature slice has a table of its own routes, and one file outside the slices joins them. The bundle's entry registers the extension with the joined table: `registerHonoExtension(routes)`.

## Where it sits in TTA

All of it lives in the inbound module of the HTTP with JSON view models Technology (`inbound-http-json-vm`), next to the Java of the same slice. It never reaches the core.

- **Cross slice** (`cross/htmlrender`): the extensions, `render`, the route types and helpers, the URL-only HTTP client, the Page table, the API clients.
- **Feature slice**: the templates, one file per route, and the slice's route table, beside the `*VM` records and Receivers of the feature.
- **Outside the slices**, in the root package: the joined route table and the bundle's entry. They need every feature, which no [slice](../../architecture/README.md#slices) may; for the same reason no slice imports them.
- **The shell** `index.html`: the one answer to every Page URL. It is no static resource: it has no URL of its own.
- **Static resources**: htmx and Bulma, vendored; the built bundle.

A template knows its View model's type, the generated route and event names and the generated Action clients, nothing else. The page's state lives in the DOM and on the server; there is no client-side store.

## Rules

### Templates

- **One template per route**, exported as `export const <RouteName> = (vm: <RouteName>VM): HtmlResult => html\`…\``, in the feature next to its VM. `hono/html` tagged templates, no JSX.
- **URLs and event names come from the generated helpers**, never literals: component URLs from `nameUrl`/`nameIdUrl`, event names from `eventName`, Action URLs from the API client (`hx-post="${reservationApi.accept()}"`). A literal slips past the type check.
- **A page composes its components** by calling their templates with its VM's parts: `${ReservationForm(vm.form)}`.
- **A component that shows changed data re-fetches itself** on a [UI event](../../../GLOSSARY.md#ui):

  ```html
  <div class="box" hx-get="${nameUrl("ReservationForm")}"
       hx-trigger="${eventName("ReservationAccepted")} from:body" hx-swap="outerHTML">
    <form hx-post="${reservationApi.accept()}" hx-swap="none">…</form>
  </div>
  ```

  The Action answers `204` and fires the event; nothing is swapped by the `204` itself, and the wrapper re-fetches, so the form comes back empty. A component that shows data uses `hx-swap="outerMorph"` instead: with `outerHTML`, an event that arrives during a running fetch is lost ([Server push with htmx](../server-push/htmx.md#a-component-that-listens)).
- **A form's fields spread their [Field constraints](../../../GLOSSARY.md#validation)**: `<input name="persons" ${attrs(vm.constraints.persons)}>`, never a hand-written `required`, `min` or `maxlength`. Each form has a `[data-form-problems]` element (`<p class="help is-danger" data-form-problems>`) for problems that name no field. Errors are never rendered by a template: the browser shows them at the fields ([HTTP JSON view models with validation](../../technologies/http-json-vm/validation.md#the-extension), [ADR 0005](../../adr/0005-form-errors-are-problem-details.md)).
- **A link to another page is a link to its Page URL**, as in the Menu ([Pages and navigation](#pages-and-navigation)), never an `hx-get` of the page's Component route into the main area with a pushed URL.
- **Stringify only in `render`.** A template returns its `HtmlResult`; calling `String(…)` on one elsewhere breaks nesting and escaping.

**A row that re-fetches on its own event.** The hono repo uses an invisible listener inside a table row, so only the changed row re-fetches:

```html
<template hx-get="…" hx-trigger="PERSON_UPDATED[detail.id == 5] from:'closest tr'"
          hx-target="closest tr" hx-swap="outerHTML"></template>
```

It also used three small devices the scaffolder does not carry:

- hyperscript for purely local behaviour: `_="on click halt the event then send PersonDetailsRow_CloseCmd(id:5)"`;
- `hx-on:click="event.stopPropagation()"` instead of `hx-trigger` on an element without a request attribute, because htmx 4 only wires `hx-trigger` on an element that also carries one;
- `hx-trigger="click consume" hx-put=… hx-swap="none"` on a Save button inside a clickable row, so the row does not see the click and the `PUT`'s `204` swaps nothing.

### Pages and navigation

Decided in the map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18) ([#20](https://github.com/svene/2026-12-06_tta/issues/20), [#19](https://github.com/svene/2026-12-06_tta/issues/19)). The Scaffolder generates it since 1.4.0.

- **The Page table drives the pages.** It maps each Page URL to the page's title and its Component routes, in order. Where its Page URLs are declared: [Where Page URLs are declared](#where-page-urls-are-declared).
- **The server answers every Page URL with the one static shell.** A path that is no Page URL stays a real `404`; there is no catch-all answering `200`. `/` answers a `302` to the [Default page](../../../GLOSSARY.md#ui), the Page table's first entry.
- **The shell fills its main area from `location.pathname`.** Before htmx processes the `body`, the bundle looks the path up in the Page table and, while `<main id="app">` is empty, puts in one placeholder per Component route, `<div hx-get="<the route's URL>" hx-trigger="load">`, and sets `document.title` from the table. An extension of the project's own, `page-table`, does it in its `htmx_before_process` hook; it sets the title again in `htmx_finally_swap`, because htmx sets the shell's own `<title>` after a swap. A path that is not in the table, which only an old bundle can meet, shows the error banner. The price: no hand-written layout around a page's placeholders; a page that needs one gets it from its page template.
- **With [i18n](../i18n/README.md), a page's title is a Message code.** The bundle translates it where it sets `document.title` and where it draws the Menu. Both wait for the Message catalog, so the Menu is filled once the catalog is there and then handed to htmx to process.
- **The Menu is drawn from the Page table**, in its order, into the shell's `<nav>`: one real link per page, `<a class="navbar-item" href="<Page URL>">`.
- **Whether htmx loads the Menu's links is the project's switch, on by default**: `hx-boost:inherited="true"` on the `<nav>`, or nothing. Plain `hx-boost="true"` boosts nothing in htmx 4, silently: inheritance is explicit there. The Scaffolder generates the boosted form.
  - **Boosted** is smoother: htmx and the bundle do not run again, and htmx swaps the `body` with the shell it gets back. The URL is pushed before the swapped body is processed, so the fill sees the new path.
  - **Real links** are simplest: every click is a plain page load, and back and forward never depend on htmx's history restore.
- **What must run once belongs in the `<head>` or the bundle**, never inline in the `<body>`: a boosted swap replaces the `body` and runs its inline scripts again.
- **An element that must outlive a navigation has an `id` and `hx-preserve`.** The Push channel's element is the one case: without them every boosted click, back and forward would close the channel and open a new one ([The channel](../server-push/htmx.md#the-channel)).
- **A page that fails to load changes nothing**: a status of 400 or more shows the error banner and keeps the current page and its URL.
- **A Component route URL is never pushed** into the history (`hx-push-url`): back, a reload or a bookmark would get its Envelope, not a page ([Navigation](../../technologies/http-json-vm/compared-with-server-html.md#navigation)).
- **Navigation from an Action names a Page URL**, never a Component route, whatever header carries it: `HX-Redirect`, or `HX-Location` if ever used. An Action may instead, or also, fire a UI event; that is unchanged.

Rejected: a client-side router that pushes URLs with `pushState` and listens to `popstate`. htmx's history restore re-fetches the pushed Page URL as a full request (`HX-Request-Type: full`, `HX-History-Restore-Request: true`, no `HX-Request`) and swaps the `body`, which the shell answers like any other request for it.

#### Where Page URLs are declared

The Page URLs are declared where the server can see them, because the server answers them:

- **With an OpenAPI spec of the view models**, each Page URL is a path in the spec, `GET` answering `text/html` (the shell), served by one Receiver. `pages.ts` must have exactly one entry per page path; the type check fails otherwise ([HTTP JSON view models with OpenAPI: Page URLs](../../technologies/http-json-vm/openapi.md#page-urls)).
- **Without one**, a Java enum `UiPage` holds them, and the build generates it into TypeScript, as it does the route names; the Page table is checked against it.

Rejected: Page URLs declared only in `pages.ts` and read by the server from a generated list. It would make the TypeScript the source of a Java fact, a direction found nowhere else in TTA.

### The extension

- **It sets `Accept`** in `htmx_config_request`. Without it the server sees `text/html` and may answer differently. Because the header admits `application/json`, the server's global mappers answer the view models' `404`, `405` and `5xx` as problem details ([HTTP JSON API: errors are problem details](../../technologies/http-jsonapi/README.md#errors-are-problem-details)); without it they would be HTML error pages, which the next rule cannot recognise. Rows 9 and 10 below therefore depend on each other.
- **It never swaps a `5xx` or a problem details response** ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)), and the shell has an `#error-banner` to show it, with a generic text. htmx 4 swaps a `4xx` body by default, and `htmx.config.noSwap` keys on the status only: `4xx` there would also stop the `4xx` HTML a non-JSON endpoint may answer. So `htmx_after_request` sets `ctx.swap = "none"` when the content type is `application/problem+json`, and returns normally. Returning `false` would cancel the event, so `htmx:after:request` listeners and `htmx:response:error` would not fire. A `5xx` stays in `noSwap`. Verified with htmx 4.0.2:

  ```ts
  htmx_after_request: (elt: Element, detail: any) => {
      const ctx = detail.ctx;
      const status: number = ctx.response?.status ?? 0;
      if (status >= 500) { failed(elt, `Server error (${status}). Please try again.`); return; }
      const contentType: string = ctx.response?.headers?.get?.("content-type") ?? "";
      if (contentType.includes("application/problem+json")) {
          ctx.swap = "none";
          if (elt instanceof HTMLFormElement) { succeeded(elt); return; } // form-problems shows it
          failed(elt, `Request failed (${status}). Please try again.`);
          return;
      }
      succeeded(elt);
      // … render the envelope
  },
  ```
  The hook runs before htmx applies `hx-status` and before the swap, and htmx's `noSwap` holds only `204`, `304` and the added `5xx`, so nothing sets `ctx.swap` back for a `4xx`. One exception: an `hx-status:4xx` attribute on the element would override it, so an element never carries one; for forms a conventions test enforces it, together with `hx-swap="none"` and `data-form-problems`. For a form, the hook marks the element succeeded rather than failed, which hides the banner, and the Form problems extension's own `htmx_after_request`, registered after this one, still runs. Verified for the form case in the Scaffolder prototype for [#5](https://github.com/svene/2026-12-06_tta/issues/5) (htmx 4.0.2, Chromium).

  With [i18n](../i18n/README.md), the banner's texts are Message codes of the application (`common.error.server`, `common.error.request`), and the status follows the translated text.
- **It renders only an envelope**: JSON whose `route` is a string. Other JSON and HTML pass through untouched.
- **A form's problem details are not its business.** A second extension, `form-problems`, in the same bundle, shows them at the form's fields through the browser's Constraint Validation API. It is part of the [validation Technique](../validation/README.md#in-the-browser), not of this one, and works the same with server-rendered HTML ([HTTP JSON view models with validation](../../technologies/http-json-vm/validation.md#the-extension)).
- **It translates problem details, with [i18n](../i18n/README.md).** The extension adds a member `text` to each violation, looked up by its Message code and parameters; for a Business rule the Problem type is the code. `form-problems` shows `text`, and `detail` where there is none, so it needs no catalog and stays the same in both UIs.

Three properties of htmx 4 shape it:

- **Extensions are global.** The hooks run for every request on the page, whatever `hx-ext` says; `<body hx-ext="hono">` only documents it. Hence the checks before rendering.
- **Hooks are synchronous.** htmx never awaits them, so every template must already be in the bundle when the response arrives. Lazy loading would need a `ctx.fetch` override in `htmx_config_request`: fetch the JSON, `await import()` the template's chunk, and return `new Response(html, {headers: {"content-type": "text/html"}})`. With [i18n](../i18n/quarkus.md#htmx--hono-the-catalog-in-the-browser) the same override holds an answer back until the Message catalog is there, so templates can call `t` synchronously.
- **Load order matters.** `registerExtension` runs when the bundle is parsed and must happen before htmx processes the page. So the shell loads htmx, its `hx-sse` extension, then the bundle, all plain `<script>`s: neither `defer`, `async` nor a module.

### The shell and its libraries

The static shell `index.html` (its content: [with Quarkus: The static shell](../../technologies/http-json-vm/quarkus.md#the-static-shell)) loads, in this order:

1. the vendored Bulma stylesheet, at a versioned path (`/css/bulma/1.0.4/bulma.min.css`);
2. htmx, vendored at a versioned path (`/js/htmx/4.0.2/htmx.js`);
3. htmx's `hx-sse` extension, from the same versioned path (`/js/htmx/4.0.2/ext/hx-sse.js`);
4. the bundle (`/js/hono/hx-hono-<hash>.js`: [Version skew](#version-skew)).

With [i18n](../i18n/README.md), **the shell holds no text**: it is one static file for every language. The bundle draws the application's name, the Menu and the language switcher, sets the title, and sets `<html lang>` at startup.

Its body opens the page's one [Push channel](../../../GLOSSARY.md#ui), on an element outside `#app` that stays across navigation ([Server push with htmx: The channel](../server-push/htmx.md#the-channel)).

**Libraries are vendored**, byte for byte, at a path that names their version: no CDN, no npm package for them, no Sass. Upgrading is a new version directory and a changed link.

**Styling is Bulma 1**, as it comes. Its classes carry the markup: `title`, `box`, `columns`/`column`, `field`/`control`/`label`/`input`, `button is-primary`, `help is-danger`, `notification is-danger`. Bulma 1 follows the OS dark mode; `data-theme="light"` on `<html>` opts out. A project may deliberately use another CSS framework instead.

### The bundle

**One file.** All templates, the extension and `hono/html` are bundled into one IIFE script. `hono/html` is inlined by the bundler, not loaded as its own runtime file. The hono repo measured its bundle at about 12 KB readable, 7.5 KB minified and 2.5 KB gzipped, of which `hono/html` is about 1.5 KB gzipped. The server compresses it. [i18n](../i18n/README.md#trade-offs) adds about 10 KB gzipped: the MessageFormat library, the English texts and the list of catalogs. Each other language is a file of its own, loaded only when it is the user's.

Minifying is safe: it keeps object keys and strings, so `registerExtension("hono")` and the hook names survive. A source map is optional.

If the bundle ever has to split:

- **split by route, not by component**: per-component chunks make a page wait for one fetch after another;
- middle grounds: coarse bundles per feature, preloading a route's chunk on `mouseenter`/`focus`, and keeping the shell's start routes in the first bundle;
- every split needs the `ctx.fetch` override above, because the hooks cannot wait;
- if the runtime should ever be separate after all: a `hono-runtime.ts` entry that exposes `hono/html` on `window`, and the template bundle built with `hono/html` external.

### Version skew

After a deploy, an open page still runs its old bundle against the new server ([Version skew](../../technologies/http-json-vm/compared-with-server-html.md#version-skew)). A project may accept that as a cost of browser rendering. If it does not, this is the documented fix, decided in [#21](https://github.com/svene/2026-12-06_tta/issues/21); the Scaffolder generates it since 1.5.0.

- **The [Bundle version](../../../GLOSSARY.md#ui) is a content hash of the bundle**, made at build time. A hash of the bundle cannot be inside the bundle, so the script reads its own from its file name. A release with an unchanged bundle reloads nothing. With [i18n](../i18n/README.md) it covers the Message catalogs too: the bundle holds the list of their hashed file names, so a changed text in any language gives a new Bundle version.
- **The bundle's file name carries the hash**, `hx-hono-<hash>.js`, and the build writes that name into the static shell. The server serves the hashed file `immutable` with a long `max-age`, and the shell, at every Page URL, `no-cache`.
- **Every answer to an htmx request carries the server's hash** in one response header, `TTA-Bundle: <hash>`, set in one place: for Component routes, Actions and errors alike. The shell needs none, it names the bundle; the JSON API's answers have none. The Envelope stays `{route, vm}`.
- **The extension compares the header with its own hash** in `htmx_before_response`, before anything reads the answer. An answer without the header, such as a proxy's error page, is no mismatch. If the two differ:
  - a Component route's answer is not rendered; the page fully reloads its Page URL, which shows the same page with the new bundle;
  - an Action has already run: if its answer navigates (`HX-Redirect`, or `HX-Location`), the browser follows it as a full page load; otherwise the page reloads. Its `HX-Trigger` is dropped, so no UI event fires on the page that is about to go;
  - unsaved input elsewhere in the page is lost.
- **It reloads at most once per server hash and tab**, remembered in `sessionStorage`. A second mismatch for the same hash shows `#error-banner` with "A new version is available. Please reload the page.", and stops; later successful requests do not hide it. Where `sessionStorage` is not available, the page never reloads by itself and only shows the banner. A navigation that the answer itself asks for is always followed.
- **Rolling deploys** with several instances can serve a new shell whose bundle an old instance lacks, a `404`: keep older bundles, and with i18n older Message catalogs, served for a while (from a CDN or a shared volume), or use sticky sessions. The loop guard keeps a page that meets both versions in turn from reloading again and again. The Scaffolder runs one instance.

Rejected: a field in the Envelope (an Action answers `204` without one), the bundle sending its hash for the server to compare, polling or a server-sent events connection in production, and a "please reload" banner while the page goes on rendering with its old templates.

### The dev loop

Two loops run side by side: the server's dev mode restarts on a Java change, and the bundler's watch mode rebuilds the bundle on a TypeScript change. The page then has to reload. The server watches the built shell, which is rewritten after each new bundle; when it changes, it pushes the UI event `DevReload` on the page's one Push channel, `/ui-events`, and the page reloads. Only the dev profile sends it ([Server push with Quarkus: Dev mode](../server-push/quarkus.md#dev-mode)).

With the [Version skew](#version-skew) fix the dev reload stays. The watch build uses the same hashed name and rewrites the shell after each build that changes the bundle, so development and production load the bundle the same way.

### What enforces them

The tta Scaffolder's htmx-hono conformance check has 17 rows; these are the browser-side rows, with their numbers there. The rest are in [HTTP with JSON view models: What enforces them](../../technologies/http-json-vm/README.md#what-enforces-them). "build" rows are checked by `HtmxHonoConventionsTest` from tta 0.7.

| # | Finding | Severity | Checked by |
|---|---|---|---|
| 8 | `String(` on a template result outside `render.ts` | minor | build |
| 9 | the extension no longer sets `Accept` in `htmx_config_request` | major | build |
| 10 | `5xx` missing from `htmx.config.noSwap`, a problem details response swapped, or no `#error-banner` in `index.html` | major | build; the problem details rule only partly: the build sees that the extension names `application/problem+json` and sets the swap to `none`, review that one guards the other |
| 11 | `index.html` does not link the vendored Bulma at its versioned path, or loads it from a CDN, unless the project deliberately uses another CSS framework | minor | build: a Bulma link that is not the vendored path; review: no Bulma and no deliberate other framework |
| 12 | `index.html` loads the bundle before htmx, or either `<script>` is `defer`, `async` or a module | major | build |
| 13 | a dev-reload bean not limited to the dev profile | major | build |
| 15 | `generated/`, `node/` or `node_modules/` not git-ignored, or committed | minor | build: not ignored; review: committed |
| 17 | the project README's `## Architecture` section lacks the htmx + Hono link, or it was changed from its generated version | minor | build: the link; review: the rest |

## Applying it to a new feature

The Java side first: the VMs, the routes and the Receivers ([HTTP with JSON view models: Applying it to a new feature](../../technologies/http-json-vm/README.md#applying-it-to-a-new-feature), steps 1–6). Build once, so the TypeScript names are generated. Then:

1. **Templates.** One `<x>-<component>.ts` per route in the feature, next to its VM, each exporting `<RouteName> = (vm: <RouteName>VM): HtmlResult => html\`…\``, following [Templates](#templates). With [i18n](../i18n/README.md#applying-it-to-a-new-feature), every text in it is `t("<code>", {…})`, and the code goes into the project's texts for each language.
2. **Route table.** One entry per route in the slice's `<x>-routes.ts`: `<RouteName>: {url: () => nameUrl("<RouteName>"), render: <RouteName>}`. A new slice's table is also joined in `routes.ts`: `...<x>Routes`. The `satisfies` check there fails until every route has an entry.
3. **API client.** One line in `api.ts` per Action Receiver: `export const <x>Api = new <X>ActionReceiverClient(urlOnly);`.
4. **Navigation.** Without OpenAPI, a new page is one `UiPage` constant: its Page URL, its title and its Component routes, in order; the Page table is generated from it and the shell is served for it. With OpenAPI, it is a path in the spec, its method on the Receiver that serves the shell, and its entry in `pages.ts`; a missing one of the last two fails the build. With i18n the title is a Message code. The Menu follows from the table; to make the page the Default page, make it the table's first entry (with OpenAPI, also the target of the Receiver's `/` redirect). A link inside a template is `<a href="<Page URL>">`. Never push a Component route URL ([Pages and navigation](#pages-and-navigation)).
5. **Build.** The type check runs before the bundle; a missing route, a renamed field or a changed Action breaks it.

## Testing

- **The type check** is the first test: `tsc --noEmit` runs in the build, before bundling. The bundler does no type check of its own; the hono repo, which built with the bundler alone, caught a missing route only in the editor.
- **The wire** is tested on the server, without a browser ([HTTP with JSON view models: Testing](../../technologies/http-json-vm/README.md#testing)): each route's envelope, each Action's `204` and event, each invalid input's `400` problem details.
- **Pages**: a server test that every Page URL answers the shell, an unknown path a `404`, and `/` a `302` to the Default page. In a browser, the [end-to-end tests](../e2e-testing/README.md) cover the Menu, back and forward, a reload of a Page URL, a page that fails to load, and the one Push channel across navigation.
- **Version skew**, with the fix: a unit test checks that the shell names the one bundle there is. Server tests check the cache headers of the bundle and the shell, and that each answer to htmx carries `TTA-Bundle`, errors included, while the shell and the JSON API do not. End-to-end tests check that a different `TTA-Bundle` causes one reload, that a second mismatch shows a lasting banner, that an Action's UI event does not fire, that its navigation is followed as a full page load, and that an answer without the header is rendered.
- **Languages**, with i18n: [i18n: Testing](../i18n/README.md#testing).
- **Templates and the extensions** run only in a browser. They are covered by [end-to-end tests](../e2e-testing/README.md). A template that does no more than lay out its VM gets no unit test; a VM that calculates something is tested in Java.

## Trade-offs

- **Templates in the browser, not on the server.** The server stays a plain JSON service and a template is TypeScript, typed by the Java VM. The price: a bundle to build, a first paint that waits for one fetch, and templates testable only in a browser. The comparison with server rendering: [HTTP with JSON view models compared with server-rendered HTML](../../technologies/http-json-vm/compared-with-server-html.md).
- **One bundle, not lazy chunks.** At about 2.5 KB gzipped there is nothing to save, and synchronous hooks make splitting cost a `ctx.fetch` override. With [i18n](../i18n/README.md) it is about 15 KB gzipped, still one file; only the catalogs of the other languages are loaded apart. Revisit when the bundle grows past what a first load should carry.
- **`hono/html` inlined, not a separate runtime.** One request, one cache entry, and no global to agree on.
- **Vendored libraries, not npm or a CDN.** No network at runtime, no Sass build, and the version is in the URL, so a cached old copy cannot linger. The price: upgrading is by hand.
- **Bulma unchanged, no extra client libraries.** The scaffolder took Bulma byte for byte from the hono repo but dropped the hono repo's hero header, its Alpine.js dark-mode toggle and Google Material Icons; Bulma follows the OS dark mode instead. It also dropped hyperscript: local behaviour is rare and htmx's `hx-on` covers it. A project that needs more client-side behaviour may add hyperscript or Alpine; the extension does not care.
- **A banner for server errors, not a swapped error page.** A `5xx` page swapped into a component breaks the layout and hides where the failure was. The same holds for any problem details response, such as a `404` for an unknown route. The banner is page-wide and per element. It shows a generic text, not the problem's `detail`: the user cannot act on a server's explanation, and it may say more than the user should see.
- **The shell for every Page URL, not a page per file.** One static file answers every page, and the Page table fills it; there is no server rendering and no catch-all. The price: a page's layout around its Component routes is no longer hand-written HTML.
- **Links in the Menu, not a client-side router.** htmx's boost and history restore, or the browser itself, do the navigation; the bundle only fills the main area from the address.
- **Version skew accepted, or a reload on a new Bundle version.** Accepting it costs nothing to build; an open page may render new View models with old templates until its next reload. The fix costs a hashed bundle, a header on every answer to htmx and a reload that loses unsaved input, and it needs care with rolling deploys. A header, not an Envelope field, because an Action's `204` has no Envelope.
- **An envelope check, not "every JSON is an envelope".** Extensions are global, so the hook sees every JSON response; checking for a string `route` leaves other JSON alone.

### Other hypermedia approaches

[Hono in front](../hono-in-front/README.md) keeps these templates but renders them on a [Front server](../../../GLOSSARY.md#ui) in front of the system, so the browser gets HTML; the browser keeps this extension's error rules. The [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project) documents the earlier projects that led here, which render the same kind of htmx application on the server: with a Java template engine, or with the same Hono templates in a second process or inside the JVM. What each side gains and loses: [HTTP with JSON view models compared with server-rendered HTML](../../technologies/http-json-vm/compared-with-server-html.md); when each approach fits: [Choosing a UI approach](../choosing-a-ui.md). Adding another as a Technique means a new `docs/techniques/<technique>/`.

### How it got here

The umbrella project's [History.md](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/blob/c936155/docs/History.md) tells the path through template engines, a second process and GraalVM; its Phase 8 forked the hono repo from the GraalVM demo and deleted the server rendering. The hono repo (2026) first ran Hono templates in the browser. The tta Scaffolder's htmx-hono option and the htmx-hono skill took it over, changing (decided in the skills repo's issue #13, amended by #14, #15 and #18):

- the layout and names: the TypeScript next to the Java of its slice, `cross/htmlrender/{app,infra,generated}`;
- the build: Node inside the Maven build instead of a system Node, and the bundler's own watch mode instead of the hono repo's Bun watcher;
- htmx 4.0.2 vendored at `/js/htmx/4.0.2/` (the hono repo had 4.0.0 under `/js/htmx.org/`, beside leftovers: htmx 2.0.8 with its `path-params` extension, hyperscript 0.9.14 and Alpine 3.15.4);
- Bulma byte for byte; the hero, the Alpine dark-mode toggle and the icons dropped;
- errors: the `400` form envelope (replaced by problem details at the fields: [ADR 0005](../../adr/0005-form-errors-are-problem-details.md)), `5xx` never swapped, the banner tracked per element (problem details never swapped: added by [ADR 0003](../../adr/0003-http-errors-are-problem-details.md), not in the source);
- the envelope check in the extension;
- the reservation example instead of the person editor;
- browser tests left to their own Technique.

## Sources

- the hono repo @5b8da7f: [architecture.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/architecture.md) (the extension, `render.ts`, the TypeScript layer, bundle shape, the htmx/hyperscript choreography, dev live-reload), [development.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/development.md) (browser bundle, dev vs production build, live reload), and its [web package](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/tree/5b8da7f/src/main/java/dev/svenehrke/demo/inbound/web) (the templates);
- the [htmx-hono skill](https://github.com/svene/2026-11-17_ai-skills/tree/544d9fe/plugins/tta/skills/htmx-hono) @544d9fe: SKILL.md "The technique" (the browser side), step 4's checklist rows 8–13, 15, 17, `references/add-page.md` steps 8–9, PROVENANCE.md;
- the [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/tree/c936155) @c936155: README, docs/Variants.md, docs/History.md (Phase 8, the throughlines), docs/Variant-Comparison.md (the architecture trade-offs, "Low lock-in", "When each model makes sense");
- the tta Scaffolder's [htmx-hono templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/htmx-hono) @60e0702: `hx-hono.ts`, `render.ts`, `route-types.ts`, `route-helpers.ts`, `api-client.ts`, `main.ts`, the reservation and order templates, `index.html`, `dev-reload.js`.
- [svene/2026-11-29_tta-scaffolder#19](https://github.com/svene/2026-11-29_tta-scaffolder/pull/19) (2026-12-11): the Menu in the shell with a static fragment `pages/<page>.html` per page, and no pushed URL; what the Scaffolder generated before 1.4.0.
- svene/2026-11-29_tta-scaffolder, PRs [#62](https://github.com/svene/2026-11-29_tta-scaffolder/pull/62), [#63](https://github.com/svene/2026-11-29_tta-scaffolder/pull/63), [#64](https://github.com/svene/2026-11-29_tta-scaffolder/pull/64) (2026-12-16, released in 1.4.0): [Pages and navigation](#pages-and-navigation) as generated, with the `page-table` extension, the title set after the swap, the preserved Push channel and the failed page load.
- svene/2026-11-29_tta-scaffolder, PRs [#65](https://github.com/svene/2026-11-29_tta-scaffolder/pull/65), [#66](https://github.com/svene/2026-11-29_tta-scaffolder/pull/66) (2026-12-17, released in 1.5.0): [Version skew](#version-skew) as generated, with the hash read from the file name, the comparison before the answer is read, and the hashed name in the watch build.
- the map [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18) (2026-12-12) and its tickets [#20](https://github.com/svene/2026-12-06_tta/issues/20) (Page URLs and the view-model spec), [#19](https://github.com/svene/2026-12-06_tta/issues/19) (which URL htmx 4 re-fetches; prototype on branch `prototype/page-urls`, `prototypes/page-urls/FINDINGS.md`, htmx 4.0.2), [#21](https://github.com/svene/2026-12-06_tta/issues/21) (version skew).
