# Hono behind with Quarkus

How Quarkus and Maven realise [Hono behind](README.md). The facts come from the prototype of 2026-12-22 ([findings](https://github.com/svene/2026-12-06_tta/blob/prototype/hono-behind/prototypes/hono-behind/FINDINGS.md)); the Scaffolder does not generate this Technique.

## Where things are

| Place | Holds |
|---|---|
| `inbound-http-json-vm`, `cross.htmlrender.infra` | `HtmlRenderFilter` (the filter pair), `RenderServerClient`; without OpenAPI also `UiPageReceiver` |
| `inbound-http-json-vm`, resources `htmlrender/` | the two static error pages |
| `ui-hono` | the Render server: `src/server.ts` with `/render`, `/problem-text` (i18n) and `/health`, the shell, the browser bundle's entry |
| `app-server` | packages the assets of `ui-hono/dist/web` into the jar |

## The filter pair

- **`@ServerRequestFilter(preMatching = true)`** marks the request with a property and sets `Accept` to `application/json`.
- **`@ServerResponseFilter` returning `Uni<Void>`** renders. It also runs for a mapped exception's answer. The `Uni` frees the thread: with one event loop, a frozen Render server and 200 page loads waiting, JSON answers took at most 170 ms. A blocked loop would have shown as 2 s.
- **The media type of problem details is read from an answer**, not from `ProblemResponse.MEDIA_TYPE`. `javac` copies the constant into the filter, and `ArchitectureTest` forbids naming `application/problem+json` there.

## The client

- **`@ApplicationScoped`, not `@Singleton`.** Quarkus creates the filters during static initialisation, when there is no `Vertx` yet. A `@Singleton` that injects it fails the start; the client proxy of an `@ApplicationScoped` bean waits for the first call.
- **A larger pool than Vert.x's default of 5 connections**: 50 in the prototype.
- **The timeout covers the whole exchange**, the wait for a pooled connection and the body included. An answer that breaks off half way is a `503`, and nothing of it is sent.

| Property | Default | |
|---|---|---|
| `render-server.url` | `http://127.0.0.1:3000` | |
| `render-server.timeout` | `2s` | rendering |
| `render-server.problem-text-timeout` | `500ms` | the texts of problem details; decided after the prototype, not tried |

Bursts of page loads around Node's keep-alive limit of 5 s gave no `503`.

## Page URLs without OpenAPI

The Page URLs are data, the constants of `UiPage`, but JAX-RS paths are annotations. So the request filter forwards a `GET` of a Page URL to an internal `UiPageReceiver` (`/uipage/{name}`), which assembles the Page envelope through the route table.

- **A direct request for `/uipage/…` answers `404`**, so it is no way around an access rule. No page may have a path there; the boot check of the Page table refuses it.
- **`quarkus.http.auth.permission.*` on a Page URL holds.** Quarkus checks it before the filter, on the URL the browser asked for. It held for every spelling tried (encoded, `//`, `;a=b`). It needs a security extension; without one the rule had no effect.
- **`@RolesAllowed` per page has no method to stand on** this way. With OpenAPI each page has its own method; not tried.

## With OpenAPI

Each page is a path in the spec with a Receiver method: [HTTP JSON view models with OpenAPI: With hono-behind](../../technologies/http-json-vm/openapi.md#with-hono-behind).

## Static files

`quarkus.http.static-resources.max-age=365D` gives the assets `public, immutable`.

## Tests

Against a project with Hono in front:

- **Unchanged**: every wire test and every Playwright spec. 40 specs passed; the one for `DevReload` in dev mode was skipped.
- **`HonoInFrontConventionsTest`**: the rule on the proxy settings goes; with OpenAPI the rule on `pages.ts` changes.
- **`PlaywrightConventionsTest`**: the URLs that show the servers are ready; with OpenAPI also how it reads `pages.ts`.
- **`WireTypeStructureTest`** (OpenAPI): it must know `prefixItems`, and that the client's two records are no Wire types.
- **`ui-hono`'s `server.test.ts`** is rewritten and much shorter.

## Not tried yet

Kubernetes, `DevReload` and the dev loop ([#88](https://github.com/svene/2026-12-06_tta/issues/88)). The prototype's Playwright suite ran against the packaged jar only.
