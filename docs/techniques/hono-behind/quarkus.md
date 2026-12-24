# Hono behind with Quarkus

How Quarkus and Maven realise [Hono behind](README.md). The facts come from the prototype of 2026-12-22, both runs ([findings](https://github.com/svene/2026-12-06_tta/blob/prototype/hono-behind/prototypes/hono-behind/FINDINGS.md)). The Scaffolder generates this Technique since 1.16.1 (`--hono-behind`, since 2.0.0 `--ui hono-behind`); where its projects differ from the prototype, the text says so.

## Where things are

| Place | Holds |
|---|---|
| `inbound-http-json-vm`, `cross.htmlrender.infra` | `HtmlRenderFilter` (the filter pair), `RenderServerClient`; `RenderServerDevReload` (dev profile only); without OpenAPI also `UiPageReceiver`, with it the interface `PageUrls` |
| `inbound-http-json-vm`, resources `htmlrender/` | the two static error pages |
| `ui-hono` | the Render server: `src/server.ts` with `/render`, `/problem-text` (i18n) and `/health`, the shell, the browser bundle's entry |
| `app-server` | packages the assets of `ui-hono/dist/web` into the jar |

## The filter pair

- **`@ServerRequestFilter(preMatching = true)`** marks the request with a property and sets `Accept` to `application/json`.
- **`@ServerResponseFilter` returning `Uni<Void>`** renders. It also runs for a mapped exception's answer. The `Uni` frees the thread: with one event loop, a frozen Render server and 200 page loads waiting, JSON answers took at most 170 ms. A blocked loop would have shown as 2 s.
- **The media type of problem details is read from an answer**, not from `ProblemResponse.MEDIA_TYPE`. `javac` copies the constant into the filter, and `ArchitectureTest` forbids naming `application/problem+json` there.

## The client

- **`@ApplicationScoped`, not `@Singleton`.** Quarkus creates the filters during static initialisation, when there is no `Vertx` yet. A `@Singleton` that injects it fails the start; the client proxy of an `@ApplicationScoped` bean waits for the first call.
- **The body is read inside the callback that sends the request**, on the event loop. As a further `compose` on the calling (virtual) thread, that step can come after the answer; its body is then lost, and the User gets an empty `200` with nothing in the log. The prototype had this fault: on two cores, about 2 answers in 1,000.
- **A larger pool than Vert.x's default of 5 connections**: 50 in the prototype.
- **The timeout covers the whole exchange**, the wait for a pooled connection and the body included. An answer that breaks off half way is a `503`, and nothing of it is sent.

| Property | Default | |
|---|---|---|
| `render-server.url` | `http://127.0.0.1:3000` | |
| `render-server.timeout` | `2s` | rendering |
| `render-server.problem-text-timeout` | `500ms` | the texts of problem details; with a hanging Render server a form error took 508 ms |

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

- **Unchanged**: every wire test and every Playwright spec. They pass against the packaged jar and against the dev loop.
- **`HonoInFrontConventionsTest`**: the rule on the proxy settings goes; with OpenAPI the rule on `pages.ts` changes.
- **`PlaywrightConventionsTest`**: the URLs that show the servers are ready; with OpenAPI also how it reads `pages.ts`.
- **`WireTypeStructureTest`** (OpenAPI): it must know `prefixItems`, and that the client's two records are no Wire types.
- **`ContractFilter`** (OpenAPI) skips `text/html` answers: the spec documents the JSON of the same URL, and an HTML `404` would fail against its problem details.
- **`ui-hono`'s `server.test.ts`** is rewritten and much shorter.

## The dev loop

`./mvnw quarkus:dev -pl app-server -am` and, in `ui-hono`, `npm run dev` on port 3000; the browser is on Quarkus's port. Run `./mvnw package` once before.

- **`npm run dev`** is `tsx watch src/dev.ts`: it restarts on a change to `ui-hono` or to the templates and message files of `inbound-http-json-vm`, and esbuild rebuilds the browser bundle. `/health` then answers another `devId`, the time of the start or of the last rebuild.
- **`RenderServerDevReload`** (`@IfBuildProfile("dev")`) polls `/health` every 500 ms and broadcasts `DevReload` on `UiEventsSSE` when the id changes and on every opening of the [Push channel](../../../GLOSSARY.md#ui). While the Render server restarts it keeps the id.
- **It also serves `/assets/dev/`** from `ui-hono/dist/dev/assets` on the disk, with `Cache-Control: no-cache`. As a resource directory of `app-server` this fails: `quarkus:dev` serves its copy in `target/classes`, which was 0.8 to 1.6 s behind, so the page reloaded with the old bundle.

A change to a template, a message file or the browser bundle showed in the open page after 450 to 650 ms. A changed Java class of `inbound-http-json-vm` reloads the page too, because `tsx` watches that directory, and the reload makes Quarkus restart; after a change to a class of another module (`core`, `app-server`) the page stays and shows the change once reloaded by hand (tried in a generated project). A View model change needs Maven for the TypeScript types.

## Kubernetes

One pod, `app-server` on the Service's port and `ui-hono` in no Service. Both have a `httpGet` readiness probe and a `preStop` sleep of 5 s; `ui-hono` has a liveness probe as well:

```yaml
- name: ui-hono
  readinessProbe:
    httpGet: {port: 3000, path: /health}
    periodSeconds: 2
  livenessProbe:
    httpGet: {port: 3000, path: /health}
    periodSeconds: 5
    failureThreshold: 3
    terminationGracePeriodSeconds: 10
```

Behind an Ingress that ends TLS, Quarkus needs its standard settings: `quarkus.http.proxy.proxy-address-forwarding`, `enable-forwarded-host` and `trusted-proxies` with the Ingress's address.

The generated `kubernetes/deployment.yaml` leaves the readiness probes at Kubernetes' default period of 10 s and has the proxy settings as a comment, because the trusted addresses depend on the cluster. Without them a `Location` behind the Ingress says `http`.

The prototype, tried on k3d on 2026-12-22 (one node, k3s 1.35.5, Traefik):

| What | Result |
|---|---|
| A request through the Ingress | `Location` with `https` and the real host; the client's forged `X-Forwarded-*` change nothing |
| Three rolling restarts under load | about 16,300 requests, none lost |
| The Render server crashes | `503` pages for about 0.7 s; if the readiness probe notices, JSON is a `503` too, for about 2 s |
| The Render server hangs | the pod leaves the Service after 6 to 8 s and is back after 23 s; without the liveness probe it did not come back |
| The Render server as a sidecar (`initContainers` with `restartPolicy: Always`) | works, no advantage seen |

The generated project, tried the same way on 2026-12-23, one run each:

| What | Result |
|---|---|
| A rolling restart, one page and one JSON request about every 100 ms | none lost |
| The Render server crashes | `503` pages for 2.4 s, JSON `503` for about 2 s of it |
| The Render server hangs | `503` pages for 25 s, until the liveness probe has restarted it; JSON `503` only for the last 2 s, since the slower readiness probe takes the pod out of the Service later |

Not tried: other Ingress controllers, more than one replica, a native image, `@RolesAllowed` per page with OpenAPI.
