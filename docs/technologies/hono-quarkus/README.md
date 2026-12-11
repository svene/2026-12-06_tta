# Hono in front of Quarkus

How a Quarkus and Maven project realises [Hono in front](../../techniques/hono-in-front/README.md): a Hono [Front server](../../../GLOSSARY.md#ui) on Node, in front of the Quarkus application of [HTTP JSON view models with Quarkus](../http-json-vm/quarkus.md). The name lists the servers in the order a request reaches them (Hono, then Quarkus); a Spring version would be `hono-spring`.

The tta Scaffolder does not offer it yet. What is here was verified in a throwaway prototype, except where a section says it is proposed.

## What a project consists of

| Module | What it holds |
|---|---|
| `inbound-http-json-vm` | unchanged: the View models, `UiRouteReceiver`, the Actions, the templates, `render.ts`, the route table and the generated `vm-types.d.ts` and `web-api.ts`; plus the Page table's source (proposed, below) |
| `ui-hono` | the Front server: `src/server.ts` (the three handlers, the pass-through, the static files), `src/shell.ts` (the shell, formerly `index.html`), the Page table's lookup, `browser/main.ts` (the browser bundle's entry) |

`ui-hono` imports the templates, `render.ts` and the route table from `inbound-http-json-vm` in place, so the generated types keep working without a copy. Quarkus no longer serves `index.html`, htmx, Bulma or the bundle.

The prototype's `ui-hono` had 181 lines, 138 without comments and blank lines: `server.ts` 128, `shell.ts` 29, the hard-coded Page table 17, `browser/main.ts` 7.

### Dependencies

Node 22.12 or later (the prototype ran 26.2.0), `hono` 5.0.1 and `@hono/node-server` 2.1.11; dev: `tsx` (runs the TypeScript), `esbuild` 0.28.2 (the browser bundle), `typescript` 7.0.2. Hono 5 ships ESM only, so `package.json` has `"type": "module"`. Of its breaking changes ([migration guide](https://github.com/honojs/hono/blob/main/docs/MIGRATION.md)) the unified wildcard rule could touch the Front server: a `*` at the end of a path matches anything, including nothing. The pass-through `app.all("*")` still matches every path, and a specific route such as `/uiroute/:name` still wins over it (checked on 5.0.1, together with `hono/html` escaping and `serve` from `@hono/node-server`).

| Script | What it runs |
|---|---|
| `bundle` | `esbuild browser/main.ts --bundle --platform=browser --format=iife --minify --sourcemap --outfile=dist/assets/js/front.js` |
| `typecheck` | `tsc --noEmit` |
| `start` | `tsx src/server.ts` |
| `dev` | `tsx watch --include ../inbound-http-json-vm/src/main/java src/server.ts` |

`tsx` does not type-check; the `typecheck` script runs in the Maven build, through `frontend-maven-plugin` as in [Node in the Maven build](../http-json-vm/quarkus.md#node-in-the-maven-build), and beside `dev` in watch mode.

## The Page table

Proposed, not yet built. The prototype's Page table was hard-coded in `ui-hono`:

```ts
export type PageEntry = {title: string; routes: {name: UiRouteName; query?: string}[]};

export const pages: Record<string, PageEntry> = {
    "/reservations": {title: "Reservations", routes: [{name: "ReservationPage"}]},
    "/reservations/new": {title: "New reservation", routes: [{name: "ReservationForm"}]},
};
```

Java owns it, as it owns `UiRouteName`: a `UiPage` enum in `cross.htmlrender.app`, one constant per page, giving its path, its title and its `UiRouteName`s with their queries. The `typescript-generator-maven-plugin` execution that writes `UiRouteName` ([Java to TypeScript](../http-json-vm/quarkus.md#java-to-typescript)) writes it too, and `ui-hono`'s table is checked with `satisfies Record<…>`, so a page naming an unknown route breaks `tsc --noEmit`. Quarkus checks it at boot, as `UiRouteReceiver` checks its route table: every route a page names has a source, and no two pages share a path.

With the [OpenAPI Technique](../../techniques/openapi/README.md) applied to the view models, `UiPage` goes with `UiRouteName`: the table is `pages.ts` in the module, typed against the spec, and the spec's `HX-Redirect` enums name the Page URLs Java sends ([HTTP JSON view models with OpenAPI: With hono-in-front](../http-json-vm/openapi.md#with-hono-in-front)).

## The server

[`@hono/node-server`](https://github.com/honojs/node-server) runs the Hono app. Its handlers, in this order:

1. `GET /assets/<version>/*`: the static files, `Cache-Control: public, max-age=31536000, immutable`.
2. `GET /uiroute/:name`: fetches the Envelope with `Accept: application/json`, answers `c.html(render(routes, route, vm))`.
3. `GET *` whose path is in the Page table: fetches the page's routes in parallel, renders them, answers the fragment or the shell around it ([Page or fragment](../../techniques/hono-in-front/README.md#page-or-fragment)), with `Vary: HX-Request, HX-Request-Type`.
4. `app.all("*")`: the pass-through.

The upstream call, in short:

```ts
const headers = new Headers();
c.req.raw.headers.forEach((value, name) => {
    const n = name.toLowerCase();
    if (n.startsWith("x-forwarded-") || n === "forwarded" || n === "host" || n === "connection") return;
    headers.set(name, value);
});
headers.set("X-Forwarded-Host", c.req.header("host"));
headers.set("X-Forwarded-Proto", new URL(c.req.url).protocol.replace(":", ""));
headers.set("X-Forwarded-For", remoteAddress);   // from the socket, via getConnInfo()
return fetch(UPSTREAM + path, {
    method, headers, body, redirect: "manual",
    // @ts-expect-error Node's fetch needs this to stream a request body
    duplex: body ? "half" : undefined,
});
```

On the way back, the pass-through drops `connection`, `keep-alive`, `transfer-encoding`, `content-encoding` and `content-length`, and copies the rest. `@hono/node-server` keeps several `Set-Cookie` headers apart. Setting `X-Forwarded-For` was decided after the prototype, which left it out (Quarkus then saw `127.0.0.1` as every client's address).

Its traps, each met in the prototype:

- `@hono/node-server` replaces the global `Response`, so `fetch(…) instanceof Response` is `false`. The render path returns `{html} | {upstream}`.
- It sets `content-type: text/plain; charset=UTF-8` on an answer that has none (`204`, `302`); it cannot be turned off.
- Node's `fetch` (undici) decodes a compressed body. Quarkus does not compress by default; once it does, dropping `content-encoding` keeps the answer right.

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

Nothing else in Quarkus changes. Authentication, authorisation and CSRF stay where they are; a `401` or `403` it answers reaches the browser unchanged.

## Deployment

One image per process, one pod:

```mermaid
flowchart LR
    B[browser] -->|public port| F
    subgraph pod
        F[ui-hono<br/>Node] -->|localhost| Q[Quarkus]
    end
```

- the `ui-hono` container listens on the public port; its readiness probe is a `GET` of a static asset or a health path of its own;
- the Quarkus container listens on `localhost`; its readiness probe is `/q/health/ready` (with `quarkus-smallrye-health`);
- both come from one Maven build and carry the same version; `/assets/<version>/` takes it from the build (the Maven project version, or a manifest esbuild writes), not from a hash computed at startup as in the prototype.

Proposed, not yet tried on a cluster: the prototype ran both as local processes.

## The dev loop

Two processes, each in its own watch mode:

- `mvn quarkus:dev` on Quarkus's port;
- `npm run dev` in `ui-hono` on the public port, pointing at Quarkus with `UPSTREAM=http://127.0.0.1:<port>`.

A template change restarts the Front server in about 250 ms (measured 226 and 275 ms); requests during the restart are refused. The browser does not reload by itself: Quarkus's dev reload watched the bundle, which is gone, so `ui-hono` needs a live-reload endpoint of its own, in the dev profile only. A View model change needs Maven to regenerate `vm-types.d.ts` (`mvn process-classes`); `tsx watch` then restarts. Not tried: `quarkus:dev` behind Hono (the prototype used the packaged jar).

## Testing

- **`tsc --noEmit`** in the build.
- **Quarkus's own tests**, unchanged ([HTTP JSON view models with Quarkus: Testing](../http-json-vm/quarkus.md#testing)).
- **`ui-hono`'s tests** (proposed), against a stub upstream on a free port: the pass-through rows, the forwarded headers, the fragment rule and the `401` trap of [the Technique's Testing](../../techniques/hono-in-front/README.md#testing).
- **Playwright** ([End-to-end testing with Quarkus](../../techniques/e2e-testing/quarkus.md)), with `baseURL` on the Front server and both processes started. The prototype's run: the existing `reservation.spec.ts` unchanged apart from its start URL (`/reservations` instead of `/`), plus specs for back, forward and reload, the cookie and `302`, and `401`/`403`; 8 tests passed on Chromium.

## Sources

See [the Technique](../../techniques/hono-in-front/README.md#sources). The prototype: a project generated by the tta Scaffolder 0.11.0 (`--htmx-hono --validation --playwright`, Java 25), Quarkus as a packaged jar on one port and `ui-hono` on another, with a fake login (`302` + `Set-Cookie`) and a filter answering `401`/`403` on one route.
