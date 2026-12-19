# Hono in front of Quarkus

How a Quarkus and Maven project realises [Hono in front](../../techniques/hono-in-front/README.md): a Hono [Front server](../../../GLOSSARY.md#ui) on Node, in front of the Quarkus application of [HTTP JSON view models with Quarkus](../http-json-vm/quarkus.md). The name lists the servers in the order a request reaches them (Hono, then Quarkus); a Spring version would be `hono-spring`.

The tta Scaffolder offers it as `--hono-in-front` from 0.12.0, as an alternative to `--htmx-hono` (`./ttaw diff --add hono-in-front` for an existing project). What is here was verified first in a throwaway prototype, then in the Scaffolder; a section that is still only proposed says so.

## What a project consists of

| Module | What it holds |
|---|---|
| `inbound-http-json-vm` | unchanged: the View models, `UiRouteReceiver`, the Actions, the templates, `render.ts`, the route table and the generated `vm-types.d.ts` and `web-api.ts`; plus the Page table's source, its writer and its boot check (below) |
| `ui-hono` | the Front server: `src/server.ts` (the three handlers, the pass-through, the static files), `src/shell.ts` (the shell, formerly `index.html`), `src/pages.ts` (the Page table), `src/main.ts` and `src/dev.ts` (the entries for production and development), `browser/main.ts` (the browser bundle's entry) with `browser/error-rules.ts`, `scripts/build.ts` (the bundles), `test/server.test.ts` |

`ui-hono` imports the templates, `render.ts` and the route table from `inbound-http-json-vm` in place, so the generated types keep working without a copy. Quarkus no longer serves `index.html`, htmx, Bulma or the bundle.

The prototype's `ui-hono` had 181 lines, 138 without comments and blank lines: `server.ts` 128, `shell.ts` 29, the hard-coded Page table 17, `browser/main.ts` 7. The Scaffolder's has 589 lines besides its tests (228), comments included: `src/` 389 (`server.ts` 207, `shell.ts` 83, `dev.ts` 51), `browser/` 126, `scripts/` 74.

### Dependencies

Node 22.12 or later (the prototype ran 26.2.0, the Maven build installs 26.13.1), `hono` 5.0.1 and `@hono/node-server` 2.1.11; dev: `tsx` 4.23.15 (runs the TypeScript), `esbuild` 0.28.2 (the bundles), `typescript` 7.0.2. `inbound-http-json-vm` and `ui-hono` each have their own `package.json` and `node_modules`, and both import `hono`: pin it to the same version in both, and mind [the two copies](#two-copies-of-hono). Hono 5 ships ESM only, so `package.json` has `"type": "module"`. Of its breaking changes ([migration guide](https://github.com/honojs/hono/blob/main/docs/MIGRATION.md)) the unified wildcard rule could touch the Front server: a `*` at the end of a path matches anything, including nothing. The pass-through `app.all("*")` still matches every path, and a specific route such as `/uiroute/:name` still wins over it (checked on 5.0.1, together with `hono/html` escaping and `serve` from `@hono/node-server`).

| Script | What it runs |
|---|---|
| `typecheck` | `tsc --noEmit` |
| `build` | `tsx scripts/build.ts`: esbuild bundles `browser/main.ts` into `dist/assets/js/front.js` and the server into `dist/server.mjs`, and copies the static files |
| `test` | `tsx --test test/*.test.ts` |
| `start` | `node dist/server.mjs` |
| `dev` | `tsx watch --clear-screen=false --include ../inbound-http-json-vm/src/main/java src/dev.ts` |

`tsx` does not type-check; `typecheck` runs in the Maven build, through `frontend-maven-plugin` 2.0.2 as in [Node in the Maven build](../http-json-vm/quarkus.md#node-in-the-maven-build), in the order `npm ci`, `typecheck`, `build`, `test`. `ui-hono` is a `pom`-packaged module. The asset version is the Maven project version (`ASSET_VERSION`); a `-SNAPSHOT` version gets a hash of the assets appended, since it changes without a new version.

## The Page table

Java owns it, as it owns `UiRouteName`, and htmx + Hono without a Front server uses the same enum and classes ([The static shell](../http-json-vm/quarkus.md#the-static-shell)): a `UiPage` enum in `cross.htmlrender.app`, one constant per page, giving its path, its title and its routes with their queries:

```java
public enum UiPage implements UiPageDefinition {
    Restaurant("/restaurant", "Restaurant", PageRoute.of(UiRouteName.RestaurantPage)),
    Tables("/tables", "Tables", PageRoute.of(UiRouteName.TablesPage)),
    Kitchen("/kitchen", "Kitchen", PageRoute.of(UiRouteName.KitchenPage)),
    ;
    // path(), title(), routes(), and a UiPageCatalog bean handing values() to infra
}
```

`UiPageDefinition`, `PageRoute` (a route and an optional fixed query such as `id=42`), `UiPageCatalog`, `PageTableWriter` and `PageTableCheck` sit in `cross.htmlrender.infra` and never name `UiPage` or `UiRouteName`; `PageRoute` takes the `UiRoute` interface the route name enum implements.

Two steps turn it into TypeScript, both in `process-classes`:

1. the `typescript-generator-maven-plugin` execution that writes `UiRouteName` ([Java to TypeScript](../http-json-vm/quarkus.md#java-to-typescript)) writes the `UiPage` union too;
2. an `exec-maven-plugin` execution runs `PageTableWriter`, which writes the table into `generated/types/ui-pages.ts`, keyed by the constant's name, `as const`.

```ts
// generated/types/ui-pages.ts
export const uiPages = {
    Restaurant: {path: "/restaurant", title: "Restaurant", routes: [{name: "RestaurantPage"}]},
    Tables: {path: "/tables", title: "Tables", routes: [{name: "TablesPage"}]},
    Kitchen: {path: "/kitchen", title: "Kitchen", routes: [{name: "KitchenPage"}]},
} as const;

// ui-hono/src/pages.ts
export type PageEntry = {path: string; title: string; routes: readonly {name: UiRouteName; query?: string}[]};
export const pages = uiPages satisfies Record<UiPage, PageEntry>;
```

A page naming an unknown route, or a page missing from the table, breaks `tsc --noEmit`. `PageTableCheck` checks the table at boot, as `UiRouteReceiver` checks its route table, and fails the boot when a page names a route no `UiRouteSource` serves, two pages share a path, a page names no route, or a path is not a plain path (it must start with `/`, carry no `?` or `#`, and lie outside the Front server's own `/uiroute/` and `/assets/`). A page may share its path with an Action: `GET /reservations` is the page, `POST /reservations` the Action.

With [i18n](../../techniques/i18n/README.md) the title is a Message code, such as `restaurant.page.title`, and `satisfies` also checks it against the generated codes; the Menu entry and the page's title are its translation.

The Front server registers one `GET` per page. A page's fixed query wins over a parameter of the same name in the request; the request's other parameters reach every route. `/` redirects to the first page.

`shell.ts` draws the [Menu](../../../GLOSSARY.md#ui) from the table. Each entry is a real link, `<a class="navbar-item" href="${page.path}">`, and the `<nav>` carries `hx-boost:inherited="true"`, so htmx loads them; a project that wants plain page loads removes it ([Hono in front: URLs](../../techniques/hono-in-front/README.md#urls)). The prototype for [#19](https://github.com/svene/2026-12-06_tta/issues/19) changed only these two lines; `server.ts` stayed as it is, in the Scaffolder too (since 1.4.0).

With the [OpenAPI Technique](../../techniques/openapi/README.md) applied to the view models, `UiPage` goes with `UiRouteName`: the table is `pages.ts` in the module, typed against the spec, and the spec's `HX-Redirect` enums name the Page URLs Java sends ([HTTP JSON view models with OpenAPI: With hono-in-front](../http-json-vm/openapi.md#with-hono-in-front)).

## The server

[`@hono/node-server`](https://github.com/honojs/node-server) runs the Hono app. Its handlers, in this order:

1. `GET /assets/<version>/*`: the static files, `Cache-Control: public, max-age=31536000, immutable`.
2. `GET /uiroute/:name`: fetches the Envelope with `Accept: application/json`, answers `c.html(render(routes, route, vm))`.
3. `GET <Page URL>`, one per row of the Page table: fetches the page's routes in parallel, renders them, answers the fragment or the shell around it ([Page or fragment](../../techniques/hono-in-front/README.md#page-or-fragment)), with `Vary: HX-Request, HX-Request-Type` (more with [i18n](#i18n)). A fragment starts with a `<title>` element holding the page's title, so htmx sets the document's title on a swap.
4. `GET /`: a `302` to the [Default page](../../../GLOSSARY.md#ui), `defaultPage` in `pages.ts` (the table's first entry).
5. `app.all("*")`: the pass-through, unchanged but for [the text in problem details](../../techniques/hono-in-front/README.md#the-one-exception-text-in-problem-details).

The Push channel `GET /ui-events` is an ordinary pass-through in production. In development a sixth handler for it comes before the pass-through and adds the dev reload to the stream ([The dev loop](#the-dev-loop)).

The upstream call, in short:

```ts
const headers = new Headers();
c.req.raw.headers.forEach((value, name) => {
    const n = name.toLowerCase();
    if (n.startsWith("x-forwarded-") || n === "forwarded" || n === "host" || n === "connection") return;
    headers.set(name, value);
});
const peer = getConnInfo(c).remote.address;       // the socket's address
const viaProxy = isTrusted(trusted, peer);        // TRUSTED_PROXIES; nobody by default
const received = c.req.raw.headers;
headers.set("X-Forwarded-Host", c.req.header("host"));
headers.set("X-Forwarded-Proto", (viaProxy && received.get("x-forwarded-proto")) || new URL(c.req.url).protocol.replace(":", ""));
headers.set("X-Forwarded-For", (viaProxy && clientAddress(received.get("x-forwarded-for"), trusted)) || peer);
return fetch(UPSTREAM + path, {
    method, headers, body, redirect: "manual",
    // @ts-expect-error Node's fetch needs this to stream a request body
    duplex: body ? "half" : undefined,
});
```

On the way back, the pass-through drops `connection`, `keep-alive`, `transfer-encoding`, `content-encoding` and `content-length`, and copies the rest. With i18n it reads an `application/problem+json` body, adds the translated text and sets its new length. `@hono/node-server` keeps several `Set-Cookie` headers apart. Setting `X-Forwarded-For` was decided after the prototype, which left it out (Quarkus then saw `127.0.0.1` as every client's address).

`clientAddress` returns the rightmost entry that is not a trusted proxy ([the rule](../../techniques/hono-in-front/README.md#behind-an-ingress-that-ends-tls)). It has to be one address, since Quarkus takes the leftmost entry of a list. `isTrusted` asks Node's `BlockList`, which also matches an IPv4 address in its IPv6 form (`::ffff:10.42.0.7`) against an IPv4 range.

Its traps, each met in the prototype:

- `@hono/node-server` replaces the global `Response`, so `fetch(…) instanceof Response` is `false`. The render path returns `{html} | {upstream}`.
- It sets `content-type: text/plain; charset=UTF-8` on an answer that has none (`204`, `302`); it cannot be turned off.
- Node's `fetch` (undici) decodes a compressed body. Quarkus does not compress by default; once it does, dropping `content-encoding` keeps the answer right.

## i18n

How [i18n](../../techniques/i18n/README.md) fits the Front server; the build is in [i18n with Quarkus](../../techniques/i18n/quarkus.md). Verified in a prototype, except the translated problem details; the Scaffolder does not generate it yet ([svene/2026-11-29_tta-scaffolder#81](https://github.com/svene/2026-11-29_tta-scaffolder/issues/81)).

`main.ts` reads the catalogs from `dist/i18n/` at startup. A page answers `Vary: HX-Request, HX-Request-Type, Cookie, Accept-Language` and `Cache-Control: private`, a `/uiroute` answer `Vary: Cookie, Accept-Language`.

### Two copies of hono

`inbound-http-json-vm` and `ui-hono` each have their own `node_modules/hono`. The current request is found through Hono's `contextStorage`, and each copy has its own `AsyncLocalStorage`. A `getContext` imported by the templates' module therefore reads the wrong one, and the language is lost. So:

- **`infra/i18n.ts` imports nothing from hono.** `contextStorage` and `getContext` are used in `ui-hono` only.
- **`ui-hono` injects the language**: at startup it calls `useCatalogs(catalogs, requestLanguage)`, where `requestLanguage` is a function that returns the current request's language.
- **`t` throws outside a request, and before `useCatalogs`**, and names the cause. Falling back to English would hide the mistake.

Rejected: one shared copy of hono. An esbuild alias covers only the production bundle, not `tsx` (dev mode and tests), and npm workspaces would change the installation and the lock files.

### The browser's own texts

The browser has no catalog, yet its error banner needs four texts, one of them when the server cannot be reached. The Front server renders them, finished, into the shell's `#error-banner`:

| Attribute | Message code |
|---|---|
| `data-forbidden` | `common.error.forbidden` |
| `data-server` | `common.error.server` |
| `data-request` | `common.error.request` |
| `data-unexpected` | `common.error.unexpected` |

- The browser reads them at each use, since a boosted navigation replaces the `body`.
- The Form problems extension takes its "request failed" text from `data-request`.
- The status comes after the text, in both UIs: "Server error. Please try again. (503)". So the text needs no parameter.
- The Front server's own errors are codes too: `common.error.answered` (it keeps its parameter `{$status}`), `common.error.render` and `common.error.unreachable`.

Rejected: the messages' sources in a `data-messages` attribute, or the `messageformat` library in the browser, for four fixed texts; a separate `#browser-messages` element.

## Quarkus

Two settings make Quarkus build its URLs from the Front server's headers:

```properties
quarkus.http.proxy.proxy-address-forwarding=true
quarkus.http.proxy.enable-forwarded-host=true
```

The first alone does not honour `X-Forwarded-Host`: a `302`'s `Location` still names Quarkus's own port. With both, it names the Front server.

With both, Quarkus believes whoever reaches it: called directly with `X-Forwarded-Host: evil.example`, its login answered `Location: https://evil.example/…`. So Quarkus listens on the pod's `localhost` only (`quarkus.http.host=127.0.0.1` in production), and names the Front server as its only trusted proxy:

```properties
quarkus.http.proxy.trusted-proxies=127.0.0.1
```

This stays as it is behind an Ingress: Quarkus still talks to the Front server only. Which Ingress to trust is the Front server's setting ([Behind an Ingress](#behind-an-ingress)).

Listening on `localhost` has a side effect: Quarkus then validates the host and answers every request for another one, forwarded or not, with `400`. So a page asked for under the project's real host name failed, while `localhost` worked. The project switches that check off in production; a deployment that knows its host names can list them in `quarkus.http.host-validation.allowed-hosts` instead, `localhost` included for the readiness probe:

```properties
%prod.quarkus.http.host-validation.require-localhost=false
```

Authentication, authorisation and CSRF stay where they are; a `401` or `403` Quarkus answers reaches the browser unchanged.

One more change: the Actions carry no `@Produces(APPLICATION_JSON)`. The browser's `Accept` reaches them unchanged, and htmx 4 sends `Accept: text/html`, which such an Action answers with `406`. Their answer is a `204` or problem details, whose media type `ProblemResponse` sets itself.

## Deployment

One image per process, one pod:

```mermaid
flowchart LR
    B[browser] -->|public port| F
    subgraph pod
        F[ui-hono<br/>Node] -->|localhost| Q[Quarkus]
    end
```

- the `ui-hono` container listens on the public port; its readiness probe only checks that the port accepts a connection;
- the Quarkus container listens on `localhost`, where the kubelet cannot reach it: an `httpGet` probe calls the pod's IP, and one on Quarkus's port is refused. Its readiness probe is therefore `/q/health/ready` (with `quarkus-smallrye-health`) on the **Front server's** port, which passes it on; it answers `502` while Quarkus is down;
- that makes `/q/health` reachable from outside as well, as every path Quarkus answers; an Ingress can leave `/q` out;
- the Front server handles `SIGTERM` itself: Node as a container's first process ignores the signal, and the pod would wait for its whole grace period. It stops accepting connections, finishes the open requests and exits after 5 seconds at the latest, which also ends open SSE streams;
- both come from one Maven build and carry the same version; `/assets/<version>/` takes it from the build (the Maven project version, or a manifest esbuild writes), not from a hash computed at startup as in the prototype.

The Scaffolder generates an example to adapt: a `Dockerfile` per image and `kubernetes/deployment.yaml` with the Deployment and its Service.

Tried on k3d (one node, k3s 1.35): the pod becomes ready, and Quarkus's port refuses a connection from outside the pod. Pages are served under a real host name through an Ingress. When Quarkus stops, the pod is not ready until its container is back. A rolling restart under load lost no request.

### Behind an Ingress

Where the Ingress ends TLS, the `ui-hono` container needs its address ([the rule and its conditions](../../techniques/hono-in-front/README.md#behind-an-ingress-that-ends-tls)):

```yaml
env:
  - name: TRUSTED_PROXIES
    value: <the Ingress's address>
```

`TRUSTED_PROXIES` takes addresses and CIDR ranges, separated by commas. An entry that is neither stops the Front server at its start, with a message naming it. The generated `kubernetes/deployment.yaml` has the setting commented out, so a project trusts nobody until it fills in its Ingress. The Scaffolder generates this since 1.8.0; an older project gets it with `./ttaw diff`.

Tried on k3d on 2026-12-17, with TLS ended at Traefik 3.6.13, F5 NGINX Ingress Controller 5.8.2 and Envoy Gateway 1.10.1:

| `TRUSTED_PROXIES` | What Quarkus sees |
|---|---|
| not set | `http` and the Ingress's address; the login cookie without `Secure` |
| the Ingress's address | `https`, the real host and the client's address, `Secure` on the cookie; forged headers change nothing |
| the pod range, the client's address kept (`externalTrafficPolicy: Local`) | the same |
| the pod range, the client's address replaced by the node (`Cluster`) | the Ingress's address; behind NGINX, **a forged client address gets through** (Envoy Gateway not tried) |
| the pod range, the client a pod in it | the Ingress's address; behind NGINX and Envoy Gateway, **a forged client address gets through** |

Not tried: several proxies in a row, and an Ingress that rewrites `Host`.

## The dev loop

Two processes, each in its own watch mode:

- `mvn quarkus:dev` on Quarkus's port;
- `npm run dev` in `ui-hono` on the public port, pointing at Quarkus with `UPSTREAM=http://127.0.0.1:<port>`.

`src/dev.ts` starts the Front server with the version `dev`, assets revalidated on every load, the browser bundle rebuilt on change, and a live reload. A template change restarts the Front server in about 250 ms (measured 226 and 275 ms in the prototype); requests during the restart are refused.

The live reload exists in development only, as the UI event `DevReload` on the page's one Push channel. Quarkus has no bundle to watch here, so the Front server sends it: in development, `ui-hono` has its own handler for `GET /ui-events`, which passes Quarkus's stream through and adds `DevReload` on each opening and after each rebuild of the browser bundle, never inside a message from Quarkus. Its id is the time of the Front server's start or of the last rebuild, so a restart after a template change counts too. The page reloads when the id differs from the first one it got ([Server push with htmx: Dev reload](../../techniques/server-push/htmx.md#dev-reload)).

A Java change reaches the browser through the Front server once Quarkus has reloaded it; Quarkus scans for changes at most every 2 s. A View model change needs Maven to regenerate `vm-types.d.ts` and `ui-pages.ts` (`mvn process-classes`); `tsx watch` then restarts.

## Testing

- **`tsc --noEmit`** in the build.
- **Quarkus's own tests**, unchanged ([HTTP JSON view models with Quarkus: Testing](../http-json-vm/quarkus.md#testing)).
- **`ui-hono`'s tests**, `node:test` run by `tsx --test` against a stub upstream on a free port: the verbatim pass-through (`Set-Cookie`, `Location`, `HX-Trigger`, problem details, `204`), a redirect passed on and not followed, the client's `X-Forwarded-*` dropped and fresh ones set, the headers behind a trusted proxy, page or fragment with `Vary`, with i18n [the language and the added text](../../techniques/i18n/README.md#testing), history restore, a `401`/`403` passed through and not rendered as a `200`, a `5xx` and a render failure, the versioned static files and the `/` redirect. These are [the Technique's Testing](../../techniques/hono-in-front/README.md#testing).
- **A conventions test** (`HonoInFrontConventionsTest` in the assembly module) for what can be checked statically: no literal route name or Page URL in `ui-hono`, no `raw(` on View model data, no `hx-push-url` on a `/uiroute/` URL, Quarkus no longer serving the shell, htmx or Bulma.
- **Playwright** ([End-to-end testing with Quarkus](../../techniques/e2e-testing/quarkus.md)), with `baseURL` on the Front server. `webServer` is an array, started in order: Quarkus, then `ui-hono`. The existing specs run unchanged apart from their start URL (a Page URL instead of `/`), plus `navigation.spec.ts`: link navigation through the Menu's links, back, forward and reload, a component swap that pushes nothing, the one Push channel across navigation, a page that fails to load, `401` and `403`. The cookie and the `302` are left to `ui-hono`'s tests. In the Scaffolder's first version (PR #15): 10 tests on Chromium, 12 with Kafka, and 10 against `quarkus:dev` with `npm run dev`.

## Sources

See [the Technique](../../techniques/hono-in-front/README.md#sources). The prototype: a project generated by the tta Scaffolder 0.11.0 (`--htmx-hono --validation --playwright`, Java 25), Quarkus as a packaged jar on one port and `ui-hono` on another, with a fake login (`302` + `Set-Cookie`) and a filter answering `401`/`403` on one route. The Scaffolder's `--hono-in-front` ([svene/2026-11-29_tta-scaffolder#15](https://github.com/svene/2026-11-29_tta-scaffolder/pull/15), 2026-12-11): projects generated with and without Kafka, built with `./mvnw verify`, their Playwright suites run on the packaged jar and on `quarkus:dev`, and `diff --add hono-in-front` applied to an existing project. The Menu's links and the preserved Push channel: [svene/2026-11-29_tta-scaffolder#62](https://github.com/svene/2026-11-29_tta-scaffolder/pull/62) (2026-12-16, 1.4.0).
