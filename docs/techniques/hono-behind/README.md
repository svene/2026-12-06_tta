# Hono behind

A [Technique](../../../GLOSSARY.md#the-architecture): the browser side of [HTTP with JSON view models](../../technologies/http-json-vm/README.md), rendered on a [Render server](../../../GLOSSARY.md#ui). The Render server is a Hono process behind the system's own server: the system sends it an [Envelope](../../../GLOSSARY.md#ui), gets HTML back, and answers the browser. The Hono `html` templates are the same ones [htmx + Hono](../htmx-hono/README.md) and [Hono in front](../hono-in-front/README.md) use.

This page has the rules; [Hono behind with Quarkus](quarkus.md) has how Quarkus and Maven realise them. Why it exists next to Hono in front: [ADR 0012](../../adr/0012-hono-behind.md). Which one fits: [Choosing a UI approach](../choosing-a-ui.md).

**Status:** a prototype confirmed the design on 2026-12-22. A second run the same day tried the rules decided after it, the dev loop and Kubernetes (k3d). The Scaffolder generates it since 1.16.1 (`--hono-behind`, since 2.0.0 `--ui hono-behind`), without a page that has parts from several slices.

## What it is

The browser talks to the system's server only. The Render server is a pure function over HTTP: Envelope in, HTML out.

```mermaid
sequenceDiagram
    participant B as browser (htmx)
    participant S as system's server
    participant R as Render server (Hono)
    B->>S: GET /reservations (a Page URL), Accept: text/html
    Note over S: the Receiver answers its Page envelope as JSON
    S->>R: {fragment: false, envelope: {page, parts}}
    R-->>S: HTML
    S-->>B: HTML
    B->>S: POST /reservations (an Action)
    S-->>B: 204, HX-Trigger: ReservationAccepted
    B->>S: GET /uiroute/ReservationList (the UI event re-fetches)
    S->>R: {fragment: true, envelope: {route, vm}}
    R-->>S: HTML fragment
    S-->>B: HTML fragment
```

**One URL, two representations.** A [Component route](../../../GLOSSARY.md#ui) or a [Page URL](../../../GLOSSARY.md#ui) answers HTML to a caller that asks for `text/html`, and the JSON Envelope to everybody else. A filter pair does this; the Receivers know nothing of it.

**A Page URL answers a [Page envelope](../../../GLOSSARY.md#ui)**, `{page, parts: [{route, vm}, …]}`: the page's name and the Envelopes of its Component routes, in order.

## Where it sits in TTA

- **The system's inbound module** (`inbound-http-json-vm`) keeps the View models, the Component routes, the Actions and the templates. It gains the filter pair, the client of the Render server, the page assembly and two static error pages, all in the cross slice `cross.htmlrender`. The client is no outbound module and has no SPI: rendering is how this module answers, not something the core needs.
- **The Render server module** (`ui-hono`) holds the shell, the Menu, the browser bundle's entry and a small server. It is no [Technology module](../../../GLOSSARY.md#structure): it holds no Receiver and calls no Handler. It never calls the system.
- **The core** and the outbound modules do not change. There is no new Technology.

## Rules

### HTML or JSON

- **The request filter runs before the matching.** For a `GET` or `HEAD` of a Component route or Page URL whose `Accept` names `text/html`, it marks the request and changes `Accept` to JSON. Without the change the Receiver, which produces JSON, would never be reached: `406`.
- **Only `text/html` by name counts.** A wildcard, which `curl`, `fetch()` and tests send, gets the JSON.
- **The response filter has the marked `200` answers rendered**, and never blocks a thread while it waits.
- **Everything else passes untouched**: Actions, other HTTP APIs, redirects, a `401` or `403`, an Action's `204` and `HX-Trigger`.

### Pages

- **The system assembles a page, and the Render server renders it in one call.** The message is `{fragment, envelope}`, with the Envelope as the Receiver answered it. The answer is finished HTML: for a full page with the shell, the title and the Menu.
- **Page or fragment**: the rule of [Hono in front](../hono-in-front/README.md#page-or-fragment). A fragment only with `HX-Request: true` and an `HX-Request-Type` that is not `full`. The system decides it and says so in `fragment`.
- **`/` answers a `302` to the [Default page](../../../GLOSSARY.md#ui)**, and the [Menu](../../../GLOSSARY.md#ui) and its links follow the [URL rules of Hono in front](../hono-in-front/README.md#urls).
- **An access rule on a Page URL holds.** The security check sees the URL the browser asked for, and any internal path a page is assembled under answers `404` from outside.

### Page parts from several slices

Without an OpenAPI spec of the view models, a page may name Component routes of any feature: the shared page Receiver goes through the route table.

With one, each page has a method on its feature's Receiver, and feature slices never depend on each other. So:

- **A page answers only the parts of its own slice.** A part of another slice is a placeholder in the template that loads itself:

  ```html
  <div hx-get="${nameUrl("KitchenOrders")}" hx-trigger="load" hx-swap="outerHTML"></div>
  ```

  The route name is checked against the spec, so the template imports nothing from the other slice. The component replaces the placeholder and from then on re-fetches itself on its UI events. If its request fails, the banner shows and the part stays away until the page is loaded again: the placeholder listens to no event.
- **A page that belongs to no feature gets a slice of its own**, with placeholders for its parts. Its own Component route has an empty View model.
- **If such a page must be complete in its first response** (_not tried_), turn the dependency around: a cross slice declares an interface (route name and query in, Envelope out), the features implement it, and a shared Receiver assembles the page. This brings back a route table, checked at boot or by the Contract test and no longer by the compiler, so it is the exception.

### Failure

Only rendering can fail in a new way. There is no retry, no circuit breaker and no fallback to rendering in the browser.

| What happens | Status | htmx request | Full page load |
|---|---|---|---|
| Render server unreachable, over the timeout, or its answer breaks off | `503` | problem details, so the banner shows | the static `5xx` page |
| a template fails | `500` | problem details | the static `5xx` page |
| the Receiver answers a `5xx` | kept | its problem details | the static `5xx` page |
| the Receiver answers a `4xx`, except `401` and `403` | kept | its problem details | the static `4xx` page |
| `401`, `403`, a redirect | kept | untouched | untouched |

- **The system holds two static error pages**, because the Render server may be the part that failed. The `5xx` page says to try again in a moment and has a reload link. The `4xx` page says that the page does not exist or cannot be shown and links to `/`; a reload would give the same answer.
- **They are for marked requests only.** An unknown path is neither a Component route nor a Page URL, so it keeps the system's own `404`.
- **In the browser**, the extension's [`401`/`403` and banner rules](../hono-in-front/README.md#in-the-browser) are those of Hono in front.

### Language

With [i18n](../i18n/README.md), text is translated where the templates run, on the Render server ([ADR 0010](../../adr/0010-message-codes-translated-where-templates-run.md)). Without it, this section does not apply.

- **The system passes on two values**: the raw `lang` cookie and `Accept-Language`. Nothing else of the request reaches the Render server, no credentials and no other cookie. The Render server chooses the language.
- **Problem details for an htmx request make a detour**: the system sends them to a second endpoint of the Render server, which adds the member `text`, and answers the result.
- **This call has a short timeout of its own**, by default 500 ms against 2 s for rendering. In the k3d run this was enough for every form error, right after cold starts too. Its failure is mild: the original goes out and the form shows the English `detail`. With one timeout of 2 s for both, a hanging Render server delayed every form error by those 2 s.

### Caching

- **Rendered answers carry `Cache-Control: private`.**
- **`Vary` is `Accept, Cookie, Accept-Language`**; on Page URLs also `HX-Request, HX-Request-Type`.
- **Static files** are served by the system, under `/assets/<version>/…`, as `public, immutable`. The rule for the path is that of [Hono in front](../hono-in-front/README.md#static-files). A `404` for an old version carries no such header.

### Security

- **The system authenticates and authorises**, as without the Render server, and is the only origin the browser talks to. There are no forwarded headers to rebuild: behind an Ingress, the framework's standard configuration applies.
- **The Render server gets data that is already authorised, and no credentials.** It decides nothing and can fetch nothing.
- **Its port is in no Service or Ingress.** It does listen on the pod's IP, for its probe, so a pod in the cluster could reach it. It would get back only its own data as HTML.

### Deployment

- **One unit**: one build, one pod, two containers. So the templates always match the system, and version skew does not arise.
- **The Render server has a plain readiness probe** on its health endpoint, at the pod's IP, **and a liveness probe** there. When it hangs, the pod leaves the Service; without the liveness probe nothing restarts it, and the pod stays out for good.
- **Both containers wait before they stop** (`preStop`), so pages still being answered find the Render server running.
- **A crashed Render server takes the pod out of the Service**, the system included: a pod is ready only while all its containers are. Failure isolation is no reason to choose this Technique.
- **Deploying the two apart** is a decision of its own, once a project needs it. The two then meet in mismatched versions.
- **In development** the system polls a start id on the Render server's health endpoint and tells the open pages to reload when it changes. It must serve the development assets fresh from the disk at that moment: a page that reloads before the new bundle is served keeps the old one, since the id does not change again.

## Applying it to a new feature

The system's side as for [HTTP with JSON view models](../../technologies/http-json-vm/README.md#applying-it-to-a-new-feature), and the templates and route table as for [htmx + Hono](../htmx-hono/README.md#applying-it-to-a-new-feature), steps 1–3. Then, for each page the user can navigate to:

1. **Without OpenAPI**: one entry in the [Page table](../../../GLOSSARY.md#ui), with its path, title and Component routes, as with Hono in front.
2. **With OpenAPI**: the page's path and Page envelope in the spec, its method on the feature's Receiver, its path in the Java list of Page URLs, and its title in `pages.ts` ([With hono-behind](../../technologies/http-json-vm/openapi.md#with-hono-behind)).
3. **Parts of another slice**: see [above](#page-parts-from-several-slices).

The filters, the client and the Render server do not change.

## Testing

- **The wire**, on the system's side, without the Render server: the tests ask for no HTML, so they get JSON and stay as they are. A Page URL is tested the same way, as its Page envelope.
- **The Render server**, on its own: an Envelope in, HTML out; page or fragment; with i18n the language and the member `text`. It needs no stub of the system.
- **The two together, with the Render server up, stopped, hanging, broken and back**: every row of the [failure table](#failure). Hanging is the case that shows a blocked thread: while page loads wait, a JSON answer must stay fast.
- **End to end** ([End-to-end testing](../e2e-testing/README.md)): the specs of Hono in front, with only the start URL changed.

## Trade-offs

Against Hono in front:

- **No proxy, more Java.** No request is passed through, so the header, body and trust rules of a proxy go. The filters, the page assembly, the client and the error pages come instead: about 330 lines of Java in the prototype, while the Hono server went from 323 to 55 lines.
- **Hidden behaviour.** The same URL answers HTML or JSON, and nothing in a Receiver shows it. An OpenAPI spec documents only the JSON.
- **A page is testable without a browser**, as JSON from the system.
- **Pages across slices, with OpenAPI.** A part of another slice takes a second request, shows just after the page, and not at all without JavaScript. The Front server fetches every route itself and does not have this limit.
- **The static error pages are English only**, also with i18n. A translated `4xx` page from the Render server could be added, with the static one as its fallback.
- **Less evidence.** The Scaffolder generates both, but Hono in front was tried behind three Ingress controllers, this one on k3d behind Traefik only.

Two runtimes, one extra hop per page and the effect of a crash are about the same in both.

## Sources

- The grilling of 2026-12-22 and the [decisions on the four open points](https://github.com/svene/2026-12-06_tta/issues/88#issuecomment-7953496604), both in [#88](https://github.com/svene/2026-12-06_tta/issues/88).
- The prototype on the branch `prototype/hono-behind` ([findings](https://github.com/svene/2026-12-06_tta/blob/prototype/hono-behind/prototypes/hono-behind/FINDINGS.md), 2026-12-22, both runs): two projects from the tta Scaffolder 1.15.0 on Quarkus 3.40.2.1, without and with OpenAPI.
- The [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/tree/c936155) @c936155: its variant with Hono behind the Java application, a simpler form.
