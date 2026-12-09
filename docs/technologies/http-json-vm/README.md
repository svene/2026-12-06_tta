# HTTP with JSON view models

A [Technology](../../../GLOSSARY.md#the-architecture): the application's own browser UI over HTTP. The server answers with [View models](../../../GLOSSARY.md#ui) as JSON, and the browser renders them into HTML. It brings the [Technology module](../../../GLOSSARY.md#structure) `inbound-http-json-vm`.

It is neither of its two neighbours:

- **HTTP with a JSON API** ([http-jsonapi](../http-jsonapi/)) serves machine clients with domain resources. A view model is shaped for one component of one UI and changes with that UI, so it gets its own module.
- **HTTP with HTML** puts the server in charge of rendering. Here no HTML is rendered on the server.

How the browser renders is not part of this Technology. The [htmx-hono Technique](../../techniques/htmx-hono/) is one way: an htmx extension that runs a Hono `html` template per route. This page describes the wire, which any browser-side renderer has to speak.

The supermarket demo's module is named `inbound-http-html`, because it predates the split. Its wire is this one.

## What it is

The UI talks to the server in two kinds of request.

**Reads: [Component routes](../../../GLOSSARY.md#ui).** Every UI component the browser can fetch has a name. `GET /uiroute/{name}` answers that component's [Envelope](../../../GLOSSARY.md#ui):

```json
{"route": "ReservationPage", "vm": {"reservations": […], "form": {"name": "", "persons": "", "errors": {}}}}
```

The browser looks up the template named by `route`, runs it on `vm`, and swaps the resulting HTML into the page. Parameters travel as query parameters: `/uiroute/PersonDetails?id=5`.

The route name travels with the data. So the browser needs no extra header and no per-element attribute to know which template to run, and the URL stays the only place where a request names its route.

A component route is not a REST resource. It is a URL for the view model of one UI component, not for a domain entity, so it lives apart from both the JSON API and the actions.

**Writes: [Actions](../../../GLOSSARY.md#ui).** A mutation goes to its own REST-like URL, never under `/uiroute`: `POST /reservations`, `PUT /person/{id}`, `DELETE /delete`. On success, its answer carries no content to render. Its headers tell the browser what to do next:

- `204` with `HX-Trigger: <event>` fires a [UI event](../../../GLOSSARY.md#ui). The components that show the changed data listen for it and re-fetch their own route. The header can carry details: `HX-Trigger: {"PERSON_UPDATED": {"id": 5}}` lets only the row of person 5 re-fetch (`hx-trigger="PERSON_UPDATED[detail.id === 5]"`).
- `HX-Redirect: /` navigates.
- Invalid input is a `400` whose body is the form's own envelope, with the submitted values and an error per field. See [HTTP JSON view models with validation](validation.md).

The header names are htmx's. A browser side without htmx would need its own equivalents; the split into empty-bodied actions and re-fetched component routes stays.

```mermaid
sequenceDiagram
    participant B as browser
    participant U as component route<br/>GET /uiroute/{name}
    participant A as action<br/>POST /reservations
    B->>U: GET /uiroute/ReservationPage
    U-->>B: {route, vm} → template → swap
    B->>A: POST name, persons
    A-->>B: 204, HX-Trigger: ReservationAccepted
    Note over B: the list listens for ReservationAccepted
    B->>U: GET /uiroute/ReservationList
    U-->>B: {route, vm} → template → swap
```

**First paint.** `GET /` serves a static HTML shell, not a server-rendered page. An element in it fetches the start page's route on load (`<main id="app" hx-get="/uiroute/ReservationPage" hx-trigger="load">`). The area stays empty until that fetch returns, a brief flash; inlining the first envelope into the shell on the server would remove it.

## Where it sits in TTA

```mermaid
flowchart LR
    B[browser] -- "GET /uiroute/{name}" --> UR["*UiReceiver<br/>inbound-http-json-vm"]
    B -- "POST / PUT / DELETE" --> AR["*ActionReceiver<br/>inbound-http-json-vm"]
    UR --> H["*Handler<br/>core"]
    AR --> H
```

- **Two kinds of Receiver.** A `*UiReceiver` builds the view models of its feature's routes from Handler reads; it never changes state. A `*ActionReceiver` handles the feature's mutations. Both are thin and never call an SPI ([architecture: Who may call whom](../../architecture/README.md#who-may-call-whom)).
- **View models belong to the module.** They are records named `*VM`, in the feature slice next to their Receiver. A page's view model composes those of its components. No view model appears in `core`, and none is shared with the JSON API's [Wire types](../../../GLOSSARY.md#validation).
- **The route dispatch is cross-slice infrastructure.** The one `GET /uiroute/{name}` endpoint, the envelope type, the header names and the form-error mapping are shared by every feature, in a cross slice. The `404`, `405` and `5xx` answers come from the application's global error mappers ([HTTP JSON API: errors are problem details](../http-jsonapi/README.md#errors-are-problem-details)). Each feature only contributes its routes.
- **One Handler, many Receivers.** The same Handler serves the JSON API and, often, a Kafka Receiver ([architecture: One Handler, many Receivers](../../architecture/README.md#one-handler-many-receivers)).

## Rules

### Component routes

- **One closed set of route names, declared once on the server** (an enum). Every component-route response is an envelope, `application/json`, with `route` set to one of these names. An unknown name is a `404` with [Problem details](../../../GLOSSARY.md#http-errors), not an envelope.
- **Each route has exactly one view-model builder.** Check it when the application starts: a route served twice or by nobody fails the boot. Checking it per request leaves a route that was added to the set but never wired to fail only when someone opens it.
- **A route's builder gets the query parameters.** A route that needs a parameter other than `id` reads it from them. The alternative, a dedicated endpoint per such route at a literal path (`/uiroute/PersonTable`, which JAX-RS matches before `/uiroute/{name}`), works too and needs no browser change, because the envelope still names the route. It costs one more place where a route is wired.
- **Read only.** A component route never changes state.

### Actions

- **Success has no body to render.** It is `204` with `HX-Trigger` naming a UI event, or `HX-Redirect`. The components that show the changed data re-fetch on the event; the action never answers with their HTML or their view models.
- **`HX-Redirect` goes to a page of the shell**, such as `/`. Redirecting to a component route would show the raw JSON in the address bar.
- **Invalid input is a `400` with the form's envelope**, never `422` and never an error page. One template renders the form with and without errors, and htmx re-renders it into the same target ([with validation](validation.md)).
- **Every other error is problem details, and is never swapped into the page.** A `404`, `405` or `5xx` answers `application/problem+json`, as on the JSON API ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)). The browser marks the element failed in an error banner with a generic text and never shows the problem's `detail` (see [htmx-hono](../../techniques/htmx-hono/)). Only the `400` form answer is an envelope, because the browser renders it.
- **Asynchronous processing needs a pushed event.** When an action only starts work (it publishes to Kafka, say), an immediate re-fetch would miss the result. The action's event then only resets the form, and the server pushes a second event over server-sent events once the result exists ([Kafka with Quarkus: With htmx-hono](../kafka/quarkus.md#with-htmx-hono)).

### Java is the source of truth

The browser renders what the server sends, so the two sides share names and shapes: route names, UI event names, view-model types and action URLs. Each is declared once, in Java, and generated into TypeScript during the build. With the [OpenAPI Technique](../../techniques/openapi/README.md), the spec is the source of truth instead, and the TypeScript is generated from it ([with OpenAPI](openapi.md)). The browser code's type check runs in the same build, so a renamed field or a misspelled route is a red build, not a blank component at runtime.

- **View-model types** come from the `*VM` records. A hand-written TypeScript type for a view model can drift.
- **Route and event names** come from their enums, as TypeScript string unions. The browser's route table must cover every route name; with TypeScript, `routes satisfies Record<UiRouteName, RouteDefinition>` makes a missing template a compile error. Templates write event names and route URLs only through helpers typed against these unions (`eventName("ReservationAccepted")`, `nameUrl("ReservationList")`, `nameIdUrl("PersonDetails", id)`), never as string literals.
- **Action URLs** come from the action Receivers. A template calls a generated client (`hx-post="${reservationApi.accept()}"`) instead of writing `/reservations`.
- **The HTTP verb is not checked by the compiler.** An `hx-post` on a URL whose Java method is `@PUT` compiles. The conformance check and an end-to-end test catch it.
- **Event names are identifiers without hyphens**, so hyperscript can `send` them unquoted. The hono repo writes `UPPER_SNAKE` for an event the server fires and `Word_Word` for one that only the browser uses; the tta Scaffolder writes `<Feature><Event>` (`ReservationAccepted`). Keep one convention per project.

### What enforces them

The tta Scaffolder's htmx-hono conformance check has 17 rows; the rows about the wire and the names are here (with their numbers there), the browser-side rows in [htmx-hono](../../techniques/htmx-hono/). From tta 0.7, `HtmxHonoConventionsTest` in the assembly module checks the rows marked "build". With the OpenAPI Technique, rows 1, 2, 3, 4, 7 and 16 read as on [with OpenAPI: What enforces them](openapi.md#what-enforces-them).

| # | Rule broken | Severity | Enforced by |
|---|---|---|---|
| 1 | the browser's route table does not cover every route name (`satisfies Record<UiRouteName, RouteDefinition>` missing) | major | build |
| 2 | a hand-written TypeScript type for a view model | major | build for a type named `*VM`; review for others |
| 3 | a literal URL in a mutation attribute (`hx-post`, `hx-put`, `hx-patch`, `hx-delete`) instead of a generated client call | major | build |
| 4 | an `hx-*` verb that differs from the HTTP annotation of the Java method behind its URL | major | build |
| 5 | an action method returning anything but `Response` (`void`, `Uni<…>`, an entity) | major | build |
| 6 | an action answering success with a body to swap instead of `204` + `HX-Trigger` (or `HX-Redirect`), or invalid input with anything but a `400` form envelope | minor | review |
| 7 | a literal URL in `hx-get`, or a literal event name in `hx-trigger`, instead of the typed helpers | minor | build |
| 14 | the TypeScript type check is not part of the build, or runs after `verify` | major | build |
| 16 | the generation driven by a script instead of typescript-generator's two executions | minor | review |
| — | a route served twice or by nobody | major | the boot (and any test that boots the application) |

## Applying it to a new feature

A page is a component route like any other, usually one that composes others. For a feature `<x>` with class prefix `<X>`:

1. **Handler.** In `core`, give the feature's Handler the reads and writes the page needs.
2. **Names.** Add each route to the route-name enum and each event to the event-name enum, prefixed with `<X>`.
3. **View models.** One `*VM` record per route, in the feature slice of `inbound-http-json-vm`. A page VM composes its components' VMs. A form VM carries the entered values as text, a `Map<String, String> errors`, and an `empty()` factory.
4. **Reads.** A `<X>UiReceiver` maps each new route to a function of the query parameters that builds its VM.
5. **Writes.** A `<X>ActionReceiver` at a literal path `/<x>`. Each method carries the HTTP verb the browser will use and answers `204` + `HX-Trigger`, `HX-Redirect`, or a `400` with the form's envelope.
6. **Generate** the TypeScript types and clients ([Quarkus](quarkus.md#java-to-typescript)). The type check fails until the browser side is done.
7. **Browser side.** One template per route, wired into the route table and the API clients ([htmx-hono](../../techniques/htmx-hono/)).
8. **Test** as below, then run the whole build.

## Testing

- **One `@QuarkusTest` per feature** in the assembly module, `<X>UiTest` (the scaffolder's `ReservationUiTest`, and `OrderUiTest` with Kafka). It drives the wire with RestAssured and asserts:
  - each route answers its envelope: `route`, and the VM's fields;
  - each action answers `204` with its event, or the redirect;
  - each invalid input answers `400` with the form's envelope and its `errors`;
  - an unknown route name answers `404` as `application/problem+json`.
- **A view model that calculates** (totals, percentages, grouping) gets a plain JUnit test next to it in `inbound-http-json-vm`. So does the route table (`UiRouteReceiverUnitTest` hands in its own routes and stub sources). Receivers themselves are tested only through `<X>UiTest`.
- **The browser side** is tested end to end ([e2e testing](../../techniques/e2e-testing/README.md)).

## Trade-offs

- **Rendering in the browser instead of on the server.** The server only serves JSON and static files: no template engine on the server, and a plain JDK. The hono repo's upstream variant ran the same Hono templates on the server, inside a pool of GraalVM JavaScript contexts, which needed a GraalVM JDK and the polyglot dependencies. The wire is also testable without a browser, because every answer is JSON. The cost: the UI needs JavaScript, the first paint flashes, and the Maven build gains a Node toolchain for the type check and the bundle.

  | | Server-rendered (upstream) | Browser-rendered (this Technology) |
  |---|---|---|
  | `/uiroute/*` answers | an HTML fragment | the `{route, vm}` envelope |
  | templates run | on the server, in a GraalVM context pool | in the browser, through an htmx extension |
  | first paint | `GET /` → `303` → `/uiroute/Page`, rendered on the server | the static shell, then a fetch on load |
  | runtime | GraalVM JDK | plain JDK |
- **The route name in the body, not in a header or attribute.** A header (`X-Route`) would need the browser to read headers, and an attribute per element would name the route twice, once in the URL and once beside it. The body is the one place that always comes with the data.
- **Boot-time route table over a `switch`.** The hono repo dispatches with a `switch` over the route enum whose `default` throws. Moving a route out to a dedicated endpoint is then just deleting its `case`, but the compiler no longer checks that every route is served, and a missing one fails on request. The scaffolder builds a table from each feature's routes at startup and fails the boot instead, which also lets features add routes without touching a shared class.
- **Generating action URLs with typescript-generator's JAX-RS client, not a script.** The hono repo had typescript-generator write only types, and a Groovy script (gmavenplus) reflect over a constants class (`HonoWebApiSharedConsts`) to write the URL templates as runtime strings. The scaffolder generates one client per action Receiver from its JAX-RS annotations instead: no script, no constants class, and the verb is visible to the conformance test.

## Sources

- the hono repo @5b8da7f:
  - [architecture.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/architecture.md), "Overview", "Request pipeline", "First paint", "Java → TS generation", "htmx / hyperscript choreography", "Key design decisions";
  - [development.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/development.md), "Generate TS from Java (VM types)", "Component URLs (uiroute) vs REST-ish mutation endpoints";
  - [VARIANT-COMPARISON.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/VARIANT-COMPARISON.md).
- the [htmx-hono skill](https://github.com/svene/2026-11-17_ai-skills/tree/544d9fe/plugins/tta/skills/htmx-hono) @544d9fe: SKILL.md "The technique", step 4's checklist, `references/add-page.md`.
- the tta Scaffolder's [htmx-hono templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/htmx-hono) @60e0702.
- the supermarket demo @07dadee: [concepts.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/concepts.md), "HTML interface vs. JSON API".
