# HTTP JSON view models with Quarkus

How the [HTTP with JSON view models Technology](README.md) is realised with Quarkus REST and Maven. A project the tta Scaffolder made with `ui=htmx-hono` (`htmx-hono=true` before 2.0.0) has all of this in its module `inbound-http-json-vm`. Its reservation slice is the reference.

## What a slice consists of

| Where | What | In the reservation slice |
|---|---|---|
| `core` | the Handler and the domain type | `ReservationHandler`, `Reservation` |
| `inbound-http-json-vm`, `cross.htmlrender.infra` | the shared dispatch: envelope, route types, the one `/uiroute` endpoint, the header names, the [Field constraints](../../../GLOSSARY.md#validation) mapping | `UiResponse`, `UiRoute`, `UiRouteSource`, `UiRouteCatalog`, `UiRouteReceiver`, `HtmxHeaders`, `Shell`, `PageReceiver` and the Page table's classes ([The static shell](#the-static-shell)), `FieldConstraints` (until [ADR 0005](../../adr/0005-form-errors-are-problem-details.md): `FormErrors`) |
| `inbound-http-json-vm`, `cross.htmlrender.app` | the application's names | `UiRouteName` (with its `Catalog`), `UiEventName`, `UiPage` ([The static shell](#the-static-shell)) |
| `inbound-http-json-vm`, feature slice | the view models and the two Receivers | `ReservationPageVM`, `ReservationFormVM`, `ReservationUiReceiver`, `ReservationActionReceiver` |
| `inbound-http-json-vm`, next to the Java | the browser side ([htmx-hono](../../techniques/htmx-hono/)) | the templates, `reservation-routes.ts`, `routes.ts`, `pages.ts`, `api.ts` |
| `inbound-http-json-vm`, `src/main/shell` | the static shell's source | `index.html` |
| `inbound-http-json-vm`, `META-INF/resources` | the vendored browser libraries | htmx, Bulma |
| assembly module | the tests | `ReservationUiTest`, `PagesTest` |

JSON comes from `quarkus-rest-jackson`. (The hono repo used JSON-B; nothing in the wire depends on the choice.)

## The envelope and the route table

```java
// cross.htmlrender.infra
public record UiResponse(UiRoute route, Object vm) {}
public interface UiRoute { String name(); }
public interface UiRouteSource {
    Map<? extends UiRoute, Function<MultivaluedMap<String, String>, Object>> routes();
}
public interface UiRouteCatalog { Collection<? extends UiRoute> all(); }
```

`UiRoute` is an interface so that the infrastructure does not know the application's enum. Jackson writes the enum constant's name, so `route` is `"ReservationPage"` on the wire.

`UiRouteReceiver` is the one endpoint, `@Path("/uiroute")`:

- On `StartupEvent`, it collects the routes of every `UiRouteSource` bean into a table. A route served by two sources fails the boot with "Route X is served by more than one UiRouteSource"; a route of the catalog that no source serves fails it with "Routes [..] not served by any UiRouteSource".
- `GET /{name}` looks the name up and calls its builder with all query parameters. An unknown name throws `NotFoundException("Unknown uiroute: " + name)`, a `404`.

The application's names live in `cross.htmlrender.app`, the header names in `cross.htmlrender.infra`:

```java
public enum UiRouteName implements UiRoute {
    ReservationPage, ReservationList, ReservationForm;   // + OrderPage, OrderList, OrderForm with Kafka

    /** Hands every value to the infra side, which cannot name this enum. */
    @Singleton
    static class Catalog implements UiRouteCatalog {
        public List<UiRouteName> all() { return List.of(values()); }
    }
}

public enum UiEventName {
    ReservationAccepted, ReservationConfirmed, GuestsLeft, OrderPlaced,
    ChannelOpened, DevReload                             // + OrderReceived with Kafka
}

public final class HtmxHeaders {
    public static final String HX_TRIGGER = "HX-Trigger";
    public static final String HX_REDIRECT = "HX-Redirect";
}
```

A feature contributes its routes as a bean:

```java
@ApplicationScoped
public class ReservationUiReceiver implements UiRouteSource {
    @Inject ReservationHandler reservationHandler;

    public Map<UiRouteName, Function<MultivaluedMap<String, String>, Object>> routes() {
        return Map.of(
                UiRouteName.ReservationPage, q -> new ReservationPageVM(list(), ReservationFormVM.empty()),
                UiRouteName.ReservationList, q -> list(),
                UiRouteName.ReservationForm, q -> ReservationFormVM.empty());
    }

    private ReservationListVM list() {
        return ReservationListVM.of(reservationHandler.accepted());
    }
}

public record ReservationFormVM(Map<String, Map<String, String>> constraints) {
    private static final ReservationFormVM EMPTY = new ReservationFormVM(FieldConstraints.of(Reservation.class));
    public static ReservationFormVM empty() { return EMPTY; }
}
```

### The hono repo's variant

The hono repo has the same envelope as `record UiResponse(String route, Object vm)` and dispatches inside one resource:

- `GET /uiroute/{name}` calls `JTSPersonRouteName.valueOf(name)`, which turns an unknown name into a `404`, then a `switch` over the enum builds the VM. Its `default` throws `IllegalStateException`, so an unserved route fails on request.
- `PersonTable` needs a `search` parameter, so it has its own method at the literal `@Path("/PersonTable")`, which JAX-RS prefers over `/{name}`, and its `case` is gone from the `switch`.

The supermarket demo's `UiResponse(String route, Object vm)` adds two factories: `of(UiRoute, vm)`, and `response(status, route, vm)`, which builds a `Response` with that status and `application/json` (used for its error fragments, see [with validation: How it got here](validation.md#how-it-got-here)). After [ADR 0005](../../adr/0005-form-errors-are-problem-details.md) no Envelope carries an error status, so `response` has no use left.

## Actions

An action Receiver has a literal `@Path` and returns `Response`. `Uni<…>` and `void` are not supported, because the generated client and the conformance test read the return type.

```java
@Path("/reservations")
public class ReservationActionReceiver {
    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_JSON)
    public Response accept(@FormParam("name") String name, @FormParam("persons") String persons) { … }
}
```

Success:

```java
return Response.noContent().header(HtmxHeaders.HX_TRIGGER, UiEventName.ReservationAccepted.name()).build();
```

With a detail, as in the hono repo's `PersonActionResource` (`PUT /person/{id}`, called with `hx-swap="none"`): `HX-Trigger: {"PERSON_UPDATED":{"id":5}}`. Its `DELETE /delete` answers `HX-Redirect: /`. Its header names are in `HTMXConsts`.

The errors are problem details from `ProblemResponse`, never an Envelope; the invalid branch is on [with validation](validation.md#with-quarkus).

## Java to TypeScript

With the [OpenAPI Technique](../../techniques/openapi/README.md), openapi-typescript generates the types from the spec instead, and this section does not apply ([with OpenAPI](openapi.md#with-quarkus)).

Two `typescript-generator-maven-plugin` (4.2.1) executions, both in `process-classes`. That phase comes after `compile`, so `mvn compile` alone does not generate; run `mvn process-classes` or later.

**`generate-vm-types`**: the types and the names.

- classes: `**.*VM`, plus `UiRouteName`, `UiEventName` and `UiPage`;
- `outputKind=module`, `outputFileType=declarationFile`, `mapClasses=asInterfaces`, `mapEnum=asUnion`;
- output: `generated/types/vm-types.d.ts`, with `type UiRouteName = "ReservationPage" | …`.

**The Page table** is data, not only names, so `PageTableWriter` writes it: from `UiPage` into `generated/types/ui-pages.ts`, in the same phase ([Hono in front with Quarkus: The Page table](../hono-quarkus/README.md#the-page-table)).

**`generate-web-api`**: the action URLs.

- classes: `**.*ActionReceiver`;
- `outputKind=module`, `outputFileType=implementationFile`, `generateJaxrsApplicationClient=true`, `restNamespacing=perResource`, `restResponseType=string`;
- output: `generated/types/web-api.ts`, one client class per action Receiver (`ReservationActionReceiverClient`), whose methods know path and verb.

The browser code binds them once, in `api.ts`:

```ts
export const {nameUrl, nameIdUrl, eventName} = routeHelpers<UiRouteName, UiEventName>();
export const reservationApi = new ReservationActionReceiverClient(urlOnly);
```

`urlOnly` (in `cross.htmlrender.infra/api-client.ts`) is an HTTP client that sends nothing and returns the URL, prefixed with `basePath` (`/`; change it for a non-default `quarkus.http.root-path`), so `reservationApi.accept()` is the string a template puts into `hx-post`. A renamed Java method or a changed path parameter breaks the type check. Form fields are not in the signatures: htmx submits them. The verb is not checked either: `hx-post` is a plain attribute, and nothing ties it to the method's `@POST` at compile time. The conformance check and an e2e test catch a mismatch.

**The hono repo's variant** generated only the types this way (classes `*Model`/`*VM`, the enums `JTSPersonRouteName` and `JTSPersonEventName`, `mapEnum=asUnion`, a declaration file). For the URLs, an inline Groovy script in gmavenplus reflected over the constants class `HonoWebApiSharedConsts.HonoWebApiConsts` (`PERSON = "/person/{id}"`, `DELETE = "/delete"`) and wrote them as runtime constants to `web-api-consts.ts`; templates filled them in with `HonoWebApiConsts.PERSON.replace('{id}', id)`. Its `routes.ts` held `personRoutes satisfies Record<JTSPersonRouteName, RouteDefinition>` and `personActionUrls`, and `jtsperson.ts` the `eventName('…')` guard. The tta skill counts the script as a deviation (row 16); the JAX-RS client replaced it.

## Node in the Maven build

`frontend-maven-plugin` 2.0.2, with Node v26.13.1 installed into the build:

| Phase | Execution |
|---|---|
| `initialize` | `install-node-and-npm`, then `npm ci --no-audit --no-fund --ignore-scripts` |
| `process-classes` | after the two generators: `typecheck` (`npm run typecheck`), then `bundle` |

So `mvn verify` fails on a TypeScript error (row 14). The bundle and the dev loop are the [htmx-hono](../../techniques/htmx-hono/) Technique's business. The module also depends on `quarkus-reactive-routes`, which serves the Push channel `/ui-events` ([Server push with Quarkus](../../techniques/server-push/quarkus.md)), and `quarkus-scheduler`, which watches the built shell for the [dev reload](../../techniques/htmx-hono/quarkus.md#dev-reload).

## The static shell

`index.html` is in `inbound-http-json-vm`'s `src/main/shell/`. The npm build writes the copy that is served, which names the hashed bundle, to `target/classes/shell/` ([The bundle](../../techniques/htmx-hono/quarkus.md#the-bundle)), outside `META-INF/resources`, so it has no URL of its own. It holds the [Push channel](../../techniques/server-push/htmx.md#the-channel), the `<nav>` of the [Menu](../../../GLOSSARY.md#ui), the error banner and the main area, the Menu and the main area empty:

```html
<div id="ui-events-channel" hx-sse:connect="/ui-events" hx-ui-events hx-preserve hidden></div>
<nav class="navbar" aria-label="main navigation" hx-boost:inherited="true">
  … <div id="menu" class="navbar-start"></div> …
</nav>
…
<div id="error-banner" class="notification is-danger" role="alert" hidden></div>
<main id="app"></main>
```

The scripts it loads, and their order, belong to [htmx-hono](../../techniques/htmx-hono/).

Quarkus answers every [Page URL](../../../GLOSSARY.md#ui) with this one file, and the bundle fills `#app` and the Menu from the [Page table](../../../GLOSSARY.md#ui) ([htmx + Hono: Pages and navigation](../../techniques/htmx-hono/README.md#pages-and-navigation)):

- **One Receiver, `PageReceiver`, serves the shell** for every Page URL: a `GET` per page path, each answering the built `index.html` as `text/html` with `Cache-Control: no-cache`, whatever the request's `HX-*` headers. A path that is no Page URL stays a `404`: no catch-all. `Shell` reads the file once, and in dev mode on every request.
- **Without OpenAPI** the pages are the constants of the Java enum `UiPage` in `cross.htmlrender.app`, the same as with Hono in front ([The Page table](../hono-quarkus/README.md#the-page-table)). `PageReceiver`, in `infra`, observes the Vert.x `Router` at startup and registers one route per page, for `GET` and `HEAD`, so a new page needs no Java but its constant. `PageTableCheck` fails the boot on a broken table; here the paths a page may not have are Quarkus's own: `/uiroute/`, `/ui-events`, `/js/`, `/css/` and `/api/`.
- **With OpenAPI** the paths come from the spec, and `PageReceiver`, in `app`, implements the generated Contract ([Page URLs](openapi.md#page-urls)).
- **`GET /` answers `302`** with `Location` set to the [Default page](../../../GLOSSARY.md#ui)'s Page URL, the Page table's first entry.

## Testing

- **`ReservationUiTest`** (`@QuarkusTest`, RestAssured) in the assembly module: `GET /uiroute/ReservationPage` answers `route` and the VM, an unknown route `404`, `POST /reservations` `204` with `HX-Trigger: ReservationAccepted`, and the invalid cases of [with validation](validation.md#testing).
- **`PagesTest`** (`@QuarkusTest`, RestAssured) in the assembly module: every Page URL answers the shell, with `no-cache`, with and without htmx's headers, an unknown path `404`, and `/` a `302` to the Page table's first entry.
- **`UiRouteReceiverUnitTest`** (JUnit, AssertJ) in `inbound-http-json-vm`: it builds a `UiRouteReceiver` with its own route enum and stub sources and checks the lookup, the `404`, and both boot failures, without Quarkus.

## Sources

See the [Technology](README.md#sources). The classes are in the tta Scaffolder's [htmx-hono templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/htmx-hono) @60e0702; the hono repo's variant is in its [architecture.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/architecture.md) and [development.md](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/development.md) @5b8da7f.
