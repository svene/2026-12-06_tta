# HTTP JSON view models with OpenAPI

How the [OpenAPI Technique](../../techniques/openapi/README.md) applies to [HTTP with JSON view models](README.md). The general rules, the generator and the Contract test are on the Technique's pages; this page adds what is particular to the view models.

With the Technique, the spec replaces Java as the source of truth for the names and shapes the browser shares with the server ([Java is the source of truth](README.md#java-is-the-source-of-truth)). The wire itself does not change: the same envelopes, the same `204` + `HX-Trigger`, the same `400` problem details ([ADR 0005](../../adr/0005-form-errors-are-problem-details.md)).

## What it is

The module's spec is `inbound-http-json-vm/src/main/openapi/inbound-http-json-vm.yaml`. It describes every Component route and every Action:

- **Each Component route is its own path**, `/uiroute/<Route>`, with a `GET` that answers the route's Envelope. A route's parameters are query parameters, as before (`/uiroute/PersonDetails?id=5`).
- **Each route's Envelope is a schema** whose `route` is a `const`, the route's name:

  ```yaml
  ReservationPageEnvelope:
    type: object
    required: [route, vm]
    properties:
      route: {const: ReservationPage}
      vm: {$ref: '#/components/schemas/ReservationPageVM'}
  ```

- **Each Action** states its form fields (`application/x-www-form-urlencoded`), its `204` with the `HX-Trigger` header as an enum of the UI events it fires, and its `400` problem details (and `409` where it has a Business rule).
- **The browser's types are generated from the spec** by openapi-typescript, and the browser code reaches URLs, route names, event names, form fields and view models only through helpers typed against them.

The tags are `<X>Ui` for a feature's routes and `<X>Action` for its Actions, so a feature has two Contracts, `<X>UiContract` and `<X>ActionContract`, implemented by its two Receivers.

## Where it sits in TTA

As on the [Technology page](README.md#where-it-sits-in-tta), with one change: **there is no shared `/uiroute/{name}` dispatch any more.** Each `<X>UiReceiver` implements its Contract, so JAX-RS dispatches to it by path. The route table, its boot-time check and the route-name enum on the Java side go; the compiler and the Contract test take over their jobs ([What goes away](#what-goes-away)).

The generated Contracts go into their feature slices, one generator run per feature, like every module's Contracts ([ADR 0008](../../adr/0008-contracts-in-their-feature-slice.md)), although these name no feature type: form parameters in, a plain `Response` out. `HtmxHeaders` and `FieldConstraints` stay in `cross.htmlrender.infra`.

## Rules

### Component routes

- **One path per route, `/uiroute/<Route>`, one Envelope schema per route, `<Route>Envelope`, with `route: {const: <Route>}`.** The set of route names is the set of these consts: the browser derives `UiRouteName` from them.
- **The Envelope is a record per route**, `record ReservationPageEnvelope(String route, ReservationPageVM vm)`, in the feature slice next to its VM, and mapped to its schema like any record an operation names directly. A convenience constructor sets `route` to the route's name, so the Receiver writes `new ReservationPageEnvelope(vm)`; the traffic layer checks it against the `const`.
- **A route's parameters are declared on its operation**, `in: query`. The generated method takes them as `String`; a missing required one is a `400` from the validator in tests, and from the Receiver's own parse at runtime.
- **An unknown route is an unknown path**: no operation matches, and the global mapper answers `404` with problem details, as before.

### Actions

- **Form fields are the request body's properties**, `application/x-www-form-urlencoded`, with an `example`. The spec states the type the browser must send (`persons: {type: integer}`); the generated method reads each field as `String` (`@FormParam`), as the form VM's text fields need ([OpenAPI: Wire types](../../techniques/openapi/README.md#wire-types)).
- **`204` declares `HX-Trigger` as a required header** with an `enum` of the event names the Action fires, or `HX-Redirect` with the target page. The browser derives `UiEventName` from these enums; the traffic layer checks the header's value against them. A header the spec marks optional is still read: `spec.ts` takes the enum from an optional header too.
- **Events the server pushes are a schema of their own**, `UiPushEvent`, a string `enum`. The push endpoint (`/ui-events`, see [Server push](../../techniques/server-push/README.md)) is not in the spec; the enum is, so `eventName` knows the pushed events too.
- **The browser's `Accept` for an Action allows problem details.** The generated Contract produces only `application/problem+json` (its `204` has no body), and Quarkus answers `406` to an `Accept` that does not allow it. htmx 4 sends `text/html`; the UI's error handling adds `application/problem+json` for every non-`GET` request. The Action rule does not change: success is still `204` with no body.
- **Required strings carry `minLength: 1` and `pattern: '\S'`**, so a blank field is invalid in the spec as it is in `parse()`.
- **`400` answers problem details**, `application/problem+json`, type `INVALID_INPUT`, with the module's own copy of the JSON API's problem schemas ([HTTP JSON API with OpenAPI: Errors in the spec](../http-jsonapi/openapi.md#errors-in-the-spec)); a Business rule's `409` likewise. Layer 3 of the Contract test expects an error whose pointer names the missing field ([OpenAPI with Quarkus: The contract test](../../techniques/openapi/quarkus.md#the-contract-test)). Before [ADR 0005](../../adr/0005-form-errors-are-problem-details.md) it answered the form's Envelope.
- **The form's Field constraints are not read from the spec.** The spec states the Domain constraints for the caller ([OpenAPI: The spec](../../techniques/openapi/README.md#the-spec)); the form View model's `constraints` is a map of strings in the spec, filled at runtime from the domain record, the one copy `parse()` checks.
- **The other problem details are not in this spec.** The view models answer `404`, `405` and `5xx` as problem details too, but the browser never shows them ([OpenAPI: Trade-offs](../../techniques/openapi/README.md#trade-offs)). Tests of them are [Invalid-input tests](../../../GLOSSARY.md#boundary).

### The browser side

- **openapi-typescript writes `generated/types/api.d.ts`** from the spec. It replaces typescript-generator's `vm-types.d.ts` and `web-api.ts`, and the `urlOnly` client.
- **One hand-written helper file**, `cross.htmlrender.infra/spec.ts`, derives everything a template needs from the generated `paths`:

  | Helper | Gives | Checked at compile time |
  |---|---|---|
  | `nameUrl(route, query?)` | `/uiroute/<Route>?…` | the route exists; its required query parameters are given |
  | `action.post(path, params?)` (and `put`, `patch`, `delete`) | the Action's URL, path parameters filled in | the path has an operation for that verb; its path parameters are given |
  | `field(verb, path, name)` | a form field's name | the Action reads a field of that name |
  | `eventName(name)` | the event name | some Action fires it, or the server pushes it (`UiPushEvent`) |
  | `VmOf<"Route">` | the route's view-model type | the route exists |
  | `UiRouteName` | the union of route names | the route table: `routes satisfies Record<UiRouteName, RouteDefinition>` |

  A template writes `hx-post="${action.post("/reservations")}"`. The verb is now in the helper's name, so `action.post` on a path that has only a `PUT` fails the type check. The attribute (`hx-post`) and the helper (`action.post`) still have to agree; the conventions test checks that.
- **Templates name literal paths only as helper arguments.** `"/reservations"` in `action.post("/reservations")` is checked against the spec; the same string in `hx-post="/reservations"` is not.

### Page URLs

The spec describes what Quarkus serves. So with htmx-hono, where Quarkus answers every [Page URL](../../../GLOSSARY.md#ui) with the static shell ([htmx + Hono: Pages and navigation](../../techniques/htmx-hono/README.md#pages-and-navigation)), the Page URLs are in the spec; with hono-in-front, where the Front server answers them, they are not ([With hono-in-front](#with-hono-in-front)). Decided in [#20](https://github.com/svene/2026-12-06_tta/issues/20); the Scaffolder generates it since 1.4.0.

- **Each Page URL is a path in the spec**, whose `GET` answers `200` with `text/html`: the shell. One Receiver serves all of them, implementing the generated Contract (tag `Pages`, `PagesContract`): a page path without its method is a compile error.
- **`/` is in the spec too**, with a `302` as its answer: the contract tests reject an answer the spec does not name. The Receiver holds the redirect's target as a constant, and a test compares it with the first entry of `pages.ts`.
- **The Page table is `cross.htmlrender.app/pages.ts`**, typed against `spec.ts` as with hono-in-front, and it must have exactly one entry per page path: a page path without an entry, or an entry without a page path, fails the type check. So does an `HX-Redirect` to a URL that is no page. The [Default page](../../../GLOSSARY.md#ui) is the entry written first. There is no `UiPage` enum.
- **The [Bundle version](../../../GLOSSARY.md#ui) is in the spec once**: its description says that each answer to htmx carries `TTA-Bundle`. The header is not declared per operation, since one filter sets it on all of them ([Version skew](../../techniques/htmx-hono/quarkus.md#version-skew)). That filter tells the shell by its media type, so `PageReceiver` sets `text/html;charset=UTF-8` itself. The bundle is a static file, not in the spec, and `ContractFilter` skips `/js/hono/`.
- **An Action that navigates names a Page URL**: `HX-Redirect` declares an `enum` of Page URLs (`HX-Location`, if ever used, likewise), never a Component route.

Rejected: Page URLs only in `pages.ts`, with Quarkus reading a list generated from it. It would make TypeScript the source of a Java fact, a direction found nowhere else in TTA.

### With hono-in-front

With a [Front server](../../../GLOSSARY.md#ui) ([Hono in front](../../techniques/hono-in-front/README.md)), the [Page table](../../../GLOSSARY.md#ui) loses its Java source: the `UiPage` enum named `UiRouteName`s and was generated with them, and both go. The Page URLs are not in the spec either: Quarkus does not serve them, the Front server does.

- **The Page table is TypeScript in the module**, `cross.htmlrender.app/pages.ts`, next to the route table, typed against `spec.ts`. A page naming an unknown route, a route without its required query, or an unknown query parameter fails the type check, which the Java `UiPage` did not catch for queries. Two pages with the same path are an object literal with a duplicate key, also a type error. The boot check in Quarkus goes, as the route table's does.
- **The spec owns the Page URLs that Java sends.** An Action that redirects declares `HX-Redirect` with an `enum` of Page URLs, and the table must have an entry for each (`satisfies Record<RedirectTarget, PageEntry>`). Java sends no other Page URL.
- **Templates link to a page through `pageUrl(path)`**, typed against the table's keys, as they reach a route through `nameUrl`. `ui-hono` still holds no literal route name or Page URL: it imports the table and its types through `inbound.ts`, and turns the object into a list, `pageList`, of `Page = PageEntry & {path}`. The key written first is the [Default page](../../../GLOSSARY.md#ui) (`defaultPage = pageList[0]`).

### With hono-behind

With a [Render server](../../../GLOSSARY.md#ui) ([Hono behind](../../techniques/hono-behind/README.md)), Quarkus answers every Page URL, so the Page URLs are in the spec, as with htmx-hono. Their answer is the JSON [Page envelope](../../../GLOSSARY.md#ui), not the shell.

- **Each Page URL is a path in the spec**, whose `GET` answers `200` with the page's own Page envelope schema: a `page` const, and `parts` as a `prefixItems` tuple of the Envelopes, in order. openapi-typescript makes a typed tuple of it, and the Contract test catches parts in the wrong order. In Java `parts` is a `List<Object>`; the record's constructor takes the typed Envelopes.
- **The page's method is on its feature's Receiver.** It answers the parts of its own slice; a part of another slice loads itself from the template ([Page parts from several slices](../../techniques/hono-behind/README.md#page-parts-from-several-slices)).
- **`pages.ts` holds only each page's path and title, in the Menu's order**, the Default page first. Names and paths are checked against the spec, and so is each `HX-Redirect` target.
- **The Page URLs are also a Java constant** in `cross.htmlrender.app`, the Default page first: the request filter needs them before JAX-RS matches a path, and `/` redirects to the first. A structural test compares the list, both ways, with the spec's paths that answer a Page envelope; a second test compares its first entry with the first of `pages.ts`. The filter is `infra` and must not name the app, so it gets the list through an interface. A list generated from `pages.ts`, as in the prototype's first run, is rejected for the reason given under [Page URLs](#page-urls).
- **The spec documents the JSON only**, not the `text/html` answer of the same URLs.

### What goes away

| Before (Java is the source of truth) | With OpenAPI |
|---|---|
| `UiRouteName` enum and its `Catalog` | the `route` consts in the spec |
| `UiRouteSource`, `UiRouteReceiver` and its boot-time table | one `<X>UiReceiver implements <X>UiContract`; the compiler demands every route's method, JAX-RS dispatches |
| the boot check "a route served twice or by nobody" | a route nobody serves fails the coverage layer, because no test can produce it; a Contract is implemented by its feature's one Receiver, which review checks |
| `UiResponse(UiRoute, Object)` | one Envelope record per route |
| `UiEventName` as the TypeScript source | the `HX-Trigger` enums and `UiPushEvent`; the Java enum stays as constants for the Receivers, and a structural test holds it to the spec both ways |
| typescript-generator's two executions, `urlOnly`, `api.ts` bindings | `npm run generate` (openapi-typescript) and `spec.ts` |
| with hono-in-front: the `UiPage` enum, its generation and its boot check | `pages.ts`, typed against `spec.ts`; the `HX-Redirect` enums for the Page URLs Java sends |
| with htmx-hono ([Page URLs](#page-urls)): the `UiPage` enum and its generation | the page paths in the spec, `GET` → `text/html`, served by one Receiver; `pages.ts` with exactly one entry per page path |

### What enforces them

The htmx-hono conformance rows that change when the Technique is applied (numbers as on the [Technology page](README.md#what-enforces-them)):

| # | Rule broken | Severity | Enforced by |
|---|---|---|---|
| 1 | the browser's route table does not cover every route name, now `UiRouteName` from `spec.ts` | major | build |
| 2 | a hand-written TypeScript type for a view model, instead of `VmOf<…>` or a schema from `api.d.ts` | major | build for a type named `*VM`; review for others |
| 3 | a literal URL in a mutation attribute instead of an `action.<verb>(…)` call | major | build |
| 4 | an `hx-<verb>` attribute whose helper is `action.<other verb>`; the helper's verb itself is checked against the spec by the compiler | major | build |
| 7 | a literal URL in `hx-get`, or a literal event name in `hx-trigger`, instead of `nameUrl` and `eventName` | minor | build |
| 16 | the TypeScript types generated by anything but openapi-typescript from the committed spec | minor | review |

Row 5 (an Action returns `Response`) holds by construction: the Contract's methods return `Response`. The row "a route served twice or by nobody" moves to the coverage layer and review, as above.

## With Quarkus

**The Receivers.** No path or verb annotations; they come from the Contract.

```java
@ApplicationScoped
public class ReservationUiReceiver implements ReservationUiContract {
    @Inject ReservationHandler reservationHandler;

    @Override
    public Response reservationPage() {
        var vm = new ReservationPageVM(list(), ReservationFormVM.empty());
        return Response.ok(new ReservationPageEnvelope(vm)).build();
    }

    @Override
    public Response reservationDetails(String id) { … }   // ?id=, as text
}

public class ReservationActionReceiver implements ReservationActionContract {
    @Override
    public Response accept(String name, String persons) {   // @FormParam on the Contract
        …
        return Response.noContent().header(HtmxHeaders.HX_TRIGGER, "ReservationAccepted").build();
    }
}
```

**The generator** is configured as on [OpenAPI with Quarkus](../../techniques/openapi/quarkus.md#the-generator), with `inputSpec` `inbound-http-json-vm.yaml`, a `schemaMappings` entry per Envelope, and one execution per feature whose `apisToGenerate` names both its tags (`ReservationUi,ReservationAction`) and whose `apiPackage` is `<root>.feature.<x>`. The VMs are nested in the Envelopes, so they need none.

**The browser's types.** openapi-typescript 7.13 needs TypeScript 5's compiler API, which TypeScript 7 no longer ships. The project keeps TypeScript 5 for the generator and runs the type check with TypeScript 7 under an npm alias:

```json
{
  "scripts": {
    "generate": "openapi-typescript src/main/openapi/inbound-http-json-vm.yaml -o src/main/java/<root>/cross/htmlrender/generated/types/api.d.ts",
    "typecheck": "npm run generate && node node_modules/tsc7/bin/tsc --noEmit"
  },
  "devDependencies": {
    "openapi-typescript": "7.13.0",
    "typescript": "5.9.3",
    "tsc7": "npm:typescript@7.0.2"
  }
}
```

(`package.json` is at the module's root; the generated types sit next to the TypeScript sources, in `cross.htmlrender.generated`.) The generation reads the spec, not compiled classes, so the `typecheck` execution of [Node in the Maven build](quarkus.md#node-in-the-maven-build) no longer has to wait for `process-classes`; it can run in `generate-sources` and fail the build before Java compiles.

**The helpers.** `spec.ts`, written once per project:

```ts
import type { components, paths } from "../generated/types/api";

type Method = "get" | "post" | "put" | "patch" | "delete";
type Op<P extends keyof paths, M extends Method> = NonNullable<paths[P][M]>;
type Ops = { [P in keyof paths]: { [M in Method]: NonNullable<paths[P][M]> }[Method] }[keyof paths];

/** Action URLs: the path must have an operation for this verb, and its path parameters are required. */
type PathFor<M extends Method> = { [P in keyof paths]: paths[P][M] extends undefined ? never : P }[keyof paths];
type PathArgs<P extends keyof paths, M extends Method> =
  Op<P, M> extends { parameters: { path: infer X } } ? ([X] extends [undefined] ? [] : [params: X]) : [];
const fill = (path: string, params?: Record<string, string | number>) =>
  params ? path.replace(/\{(\w+)\}/g, (_, k) => encodeURIComponent(String(params[k]))) : path;
const verb = <M extends Method>() => <P extends PathFor<M> & string>(path: P, ...a: PathArgs<P, M>) =>
  fill(path, a[0] as Record<string, string | number> | undefined);
export const action = { post: verb<"post">(), put: verb<"put">(), patch: verb<"patch">(), delete: verb<"delete">() };

/** The form fields an Action reads. */
type FormOf<P extends keyof paths, M extends Method> =
  Op<P, M> extends { requestBody?: { content: { "application/x-www-form-urlencoded": infer F } } } ? F : never;
export const field = <M extends Method, P extends PathFor<M> & string>(_m: M, _p: P, name: keyof FormOf<P, M> & string) => name;

/** Route names and view models, from the `route` consts of the envelopes. */
type Ok<O> = O extends { responses: { 200: { content: { "application/json": infer E } } } } ? E : never;
export type Envelope = Extract<Ok<Ops>, { route: string }>;
export type UiRouteName = Envelope["route"];
export type VmOf<R extends UiRouteName> = Extract<Envelope, { route: R }>["vm"];

/** Component-route URLs, with the route's query parameters typed. */
type QueryOf<R extends string> = `/uiroute/${R}` extends keyof paths
  ? Op<`/uiroute/${R}`, "get"> extends { parameters: { query?: infer Q } } ? Q : undefined
  : undefined;
export const nameUrl = <R extends UiRouteName>(route: R, ...q: [QueryOf<R>] extends [undefined] ? [] : [query: NonNullable<QueryOf<R>>]) =>
  `/uiroute/${route}` + (q[0] ? "?" + new URLSearchParams(q[0] as Record<string, string>) : "");

/** A header's enum, required or optional; unknown is what the headers' index signature gives when it is absent. */
type Present<T> = unknown extends T ? never : Exclude<T, undefined>;

/** Event names, from the HX-Trigger header enums and the UiPushEvent enum (events pushed over server-sent events). */
type Trig<O> = O extends { responses: infer R }
  ? { [S in keyof R]: R[S] extends { headers: { "HX-Trigger"?: infer T } } ? Present<T> : never }[keyof R] : never;
export type UiEventName = Trig<Ops> | components["schemas"]["UiPushEvent"];
export const eventName = <E extends UiEventName>(e: E) => e;
```

`spec.ts` also gives the Page table its types, with both UIs: the Page URLs Java redirects to, and a page's routes with their queries.

```ts
/** Page URLs an Action redirects to, from the HX-Redirect header enums. */
type Redir<O> = O extends { responses: infer R }
  ? { [S in keyof R]: R[S] extends { headers: { "HX-Redirect"?: infer T } } ? Present<T> : never }[keyof R] : never;
export type RedirectTarget = Redir<Ops>;

/** One Component route of a page; its query is required when the route has a required parameter. */
export type PageRoute = { [R in UiRouteName]:
  [QueryOf<R>] extends [undefined] ? { name: R } :
  {} extends NonNullable<QueryOf<R>> ? { name: R; query?: NonNullable<QueryOf<R>> } :
  { name: R; query: NonNullable<QueryOf<R>> } }[UiRouteName];
export type PageEntry = { title: string; routes: PageRoute[] };
```

`pages.ts`:

```ts
import type { PageEntry, RedirectTarget } from "../infra/spec";

export const pages = {
  "/reservations": { title: "Reservations", routes: [{ name: "ReservationPage" }] },
  "/reservations/new": { title: "New reservation", routes: [{ name: "ReservationForm" }] },
} satisfies Record<string, PageEntry> & Record<RedirectTarget, PageEntry>;

export type PageUrl = keyof typeof pages;
export const pageUrl = <P extends PageUrl>(path: P) => path;
```

With [i18n](../../techniques/i18n/README.md#text-in-templates) a title is a [Message code](../../../GLOSSARY.md#messages), such as `reservation.list.title`, and `PageEntry` types it as one, so a title without a text fails the type check.

That `satisfies` is the one for hono-in-front, whose Page URLs are not in the spec. With htmx-hono they are, so `spec.ts` also derives them, and the table must match them exactly:

```ts
/** The Page URLs: the paths whose GET answers the shell, `text/html`. */
export type PagePath = { [P in keyof paths]:
  paths[P]["get"] extends { responses: { 200: { content: { "text/html": unknown } } } } ? P : never }[keyof paths];

// pages.ts
satisfies Record<PagePath, PageEntry> & Record<Exclude<RedirectTarget, PagePath>, never>
```

A link: `<a href="${pageUrl("/reservations")}">`.

A template:

```ts
export const ReservationPage = (vm: VmOf<"ReservationPage">): HtmlResult => html`
  <form hx-post="${action.post("/reservations")}" hx-swap="none">
    <input name="${field("post", "/reservations", "name")}" ${attrs(vm.form.constraints.name)}>
  </form>
  <ul hx-get="${nameUrl("ReservationPage")}" hx-trigger="${eventName("ReservationAccepted")} from:body">
    ${vm.reservations.map(r => html`
      <li><a hx-get="${nameUrl("ReservationDetails", {id: r.id})}">${r.name}</a>
          <button hx-delete="${action.delete("/reservations/{id}", {id: r.id})}">cancel</button></li>`)}
  </ul>`;
```

A wrong verb, a missing parameter, a misspelled field, route or event each fail the type check. The message is not always plain: `action.put("/reservations")` on a path with only a `POST` reports "Expected 2 arguments, but got 1".

## Applying it to a new feature

The Technology's [steps](README.md#applying-it-to-a-new-feature) change in three places:

- **Step 2, names**: add the routes' paths and Envelope schemas, and the Actions' `HX-Trigger` enums, to the spec, not to Java enums.
- **Step 4, reads**: `<X>UiReceiver implements <X>UiContract`, one method per route.
- **Step 6, generate**: `npm run generate` (or the build). The type check fails until the browser side is done.
- **With hono-in-front, Page URLs**: add the page to `pages.ts`; an Action that redirects to it names it in its `HX-Redirect` enum.
- **With hono-behind, Page URLs** ([With hono-behind](#with-hono-behind)): add the page's path and Page envelope to the spec, its method to the feature's Receiver, its path to the Java list, and its title to `pages.ts`; an Action that redirects to it names it in its `HX-Redirect` enum.
- **With htmx-hono, Page URLs** ([Page URLs](#page-urls)): add the page's path to the spec, `GET` → `text/html`, and its method to the Receiver that serves the shell; add the page to `pages.ts`; an Action that redirects to it names it in its `HX-Redirect` enum.

And the Technique's [steps](../../techniques/openapi/README.md#applying-it-to-a-new-feature) apply: an `example` for each Action's form, `schemaMappings` for each new Envelope, the structural test for each new record.

## Testing

- **`<X>UiTest` stays** and becomes layer 4: each exchange it makes is validated against the spec, the Envelope's `route` const and the `HX-Trigger` enum included.
- **Layer 3** sends each Action's form `example` without one field and expects `400` problem details with an error whose pointer is `#/<field>`.
- **The route table's unit test** (`UiRouteReceiverUnitTest`) goes with the table.
- **A structural test** (`WireTypeStructureTest`) holds the Java `UiEventName` constants to the spec's `HX-Trigger` enums and `UiPushEvent`, both ways.
- **The conventions test** reads the TypeScript and checks that the route table is `satisfies Record<UiRouteName, RouteDefinition>` and that `pages.ts` is typed against the spec.
- **A test of an unknown route** is an Invalid-input test: no operation matches it on purpose.

## Trade-offs

- **One path per route over one `/uiroute/{name}` operation with a `oneOf`.** A single operation whose `200` is a `oneOf` of every Envelope, discriminated by `route`, keeps the shared dispatch. But a `oneOf` says only that the answer is one of the Envelopes, not which one belongs to which name, so neither the compiler nor the validator can tell that `ReservationList` answered the page's Envelope. Its query parameters also become the union of every route's. One path per route states each route's answer and parameters exactly, and the Contract makes each route's method compulsory.
- **The route name appears twice per route**, in the path and in the `const`. Layer 4 holds the two together for every route a test opens, and layer 5 makes sure every route is opened.
- **An event with details does not fit an enum.** `HX-Trigger: {"PERSON_UPDATED": {"id": 5}}` is JSON, not a name. Such an Action declares the header as `type: string` with a `pattern`, or as a JSON schema of its own, and `eventName` does not know the event; declare the name in a second header enum, or keep it in a hand-written union, and say so in review.
- **Two TypeScript versions in the build.** The alias goes away once openapi-typescript supports TypeScript 7's API.
- **Without the Technique**, the view models keep Java as the source of truth and typescript-generator ([Quarkus: Java to TypeScript](quarkus.md#java-to-typescript)). Both stay valid; a project applies the Technique to the view models when it applies it to the JSON API, so one source of truth covers both.

## Sources

See the [Technique](../../techniques/openapi/README.md#sources). The helpers and the template above were type-checked against a prototype spec (openapi-typescript 7.13.0, TypeScript 5.9.3; TypeScript 7.0.2 for the type check in the json-vm prototype). The Page table's types were checked the same way on 2026-12-11 (TypeScript 7.0.2): an unknown route, a missing required query, an unknown query parameter, a missing redirect target, a duplicate path and an unknown `pageUrl` each fail the type check.

The [tta Scaffolder](https://github.com/svene/2026-11-29_tta-scaffolder) builds all of this with `openapi` and htmx-hono or hono-in-front, since [PR #16](https://github.com/svene/2026-11-29_tta-scaffolder/pull/16) (2026-12-11), and the Page URLs with htmx-hono since [PR #63](https://github.com/svene/2026-11-29_tta-scaffolder/pull/63) and [PR #64](https://github.com/svene/2026-11-29_tta-scaffolder/pull/64) (2026-12-16, 1.4.0), and the version-skew fix since [PR #65](https://github.com/svene/2026-11-29_tta-scaffolder/pull/65) and [PR #66](https://github.com/svene/2026-11-29_tta-scaffolder/pull/66) (2026-12-17, 1.5.0); its generated projects pass `mvn verify` and their Playwright tests.
