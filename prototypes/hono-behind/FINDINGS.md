# Findings: Hono behind (issue #88)

2026-12-22. **The design holds.** All four criteria pass, without and with OpenAPI. Four points needed a decision (below); they
are decided and were tried in a [second run](#second-run-2026-12-22-what-was-decided-after-the-first), with k3d and the dev loop.

## The criteria

| # | Criterion | Result |
|---|---|---|
| 1 | The filter pair works without blocking the event loop, on Page URLs too | Yes. One event loop, Render server stopped with `SIGSTOP`, 200 page loads waiting: JSON answers on the same loop took 119 ms (plain) and 170 ms (openapi) at worst, 9 and 6 ms before. A blocked loop would show as 2 s. On a machine busy with other builds the worst was 354 ms. |
| 2 | Wire tests unchanged, Playwright specs with only the start URL changed | Yes. No spec and no wire test file changed. 40 specs pass, 1 is skipped (`DevReload` in dev mode), in both variants. Convention tests did change, see below. |
| 3 | A stopped or hanging Render server gives the answers of points 4 and 6 | Yes, also for a template error (`500`) and an answer that breaks off half way (`503`, nothing of it sent). After a restart the first request is a `200`. |
| 4 | The same with OpenAPI, one page with two Component routes | Yes: `/tables` answers `TablesPage` and `OccupiedTables`. |

`checks/checks.mjs` covers 1 and 3. It also sends bursts of page loads around Node's 5 s keep-alive limit; none became a
`503`.

## To decide

1. **With OpenAPI, Quarkus needs to know the pages.** Point 3 keeps the Menu's order in `pages.ts` only. But the
   filter must know which paths are Page URLs, and Quarkus answers `/` with the default page. The prototype has
   `ui-hono`'s build write `page-urls.txt` into the jar, from `pages.ts`. The alternative is a list in Java, a second
   source.
2. **A `4xx` on a full page load.** Point 4 names only `5xx`. Without a rule the browser would show raw problem details,
   since the filter asks the Receiver for JSON. The prototype answers the static error page for every status from 400,
   except `401` and `403`. Its text ("try again in a moment") does not fit a `404`.
3. **A hanging Render server delays every form error by the timeout.** Point 6 sends problem details to it first, so
   the user waits 2 s for the English text (measured: 2.0 s). Stopped, it is immediate. A shorter timeout for this
   call alone would shorten the wait.
4. **A page with parts from two feature slices, with OpenAPI.** Its Receiver method belongs to one slice and would need
   the other's Handler. Not tried: both routes of `/tables` are in the reservation slice. Without OpenAPI the question
   does not arise, the shared `UiPageReceiver` goes through the route table.

## For the Technique

- **Page URLs without OpenAPI** are data (`UiPage`), JAX-RS paths are annotations. The request filter forwards a `GET`
  of a Page URL to an internal `UiPageReceiver` (`/uipage/{name}`), and answers a direct request for that path `404`.
  Quarkus checks `quarkus.http.auth.permission.*` before the filter, on the URL the browser asked for: a rule on
  `/kitchen` held for every spelling tried (encoded, `//`, `;a=b`, ...), as on an ordinary path. It needs a security
  extension; without one the rule had no effect. `@RolesAllowed` per page has no method to stand on this way (with
  OpenAPI each page has its own); not tried.
- **The Render server's client is `@ApplicationScoped`.** Quarkus creates the filters during static initialisation;
  a `@Singleton` that injects `Vertx` fails the start.
- **The client's pool** needs more than Vert.x's default of 5 connections (50 here), and the timeout must cover the
  wait for a connection and the body.
- **One message to the Render server**: `{fragment, envelope}`, the Envelope as the Receiver answered it. So the filter
  needs no knowledge of the Envelope types and is nearly the same in both variants.
- **`HX-Request-Type: full` with `HX-Request: true`** (a Menu click) gets the full document, but problem details on
  failure.
- **The assets** come from `ui-hono/dist/web`, packaged by app-server. `quarkus.http.static-resources.max-age=365D` gives
  `public, immutable`; a `404` for an old version carries no such header.
- **OpenAPI**: a page Envelope's `parts` is a `prefixItems` tuple. openapi-typescript makes a typed tuple of it, and the
  Contract test catches parts in the wrong order (tried). In Java it is `List<Object>`.
- **The spec documents the JSON only**, not the `text/html` answer of the same URLs.

## Tests that change

- `HonoInFrontConventionsTest`: the proxy settings rule goes; with OpenAPI the rule on `pages.ts` changes.
- `PlaywrightConventionsTest`: the ready URLs; with OpenAPI also how it reads `pages.ts`.
- `WireTypeStructureTest` (OpenAPI): `prefixItems`, and the client's two records are not Wire types.
- `ArchitectureTest` is unchanged, but its rule against naming `application/problem+json` also hits the constant
  `ProblemResponse.MEDIA_TYPE`, which javac copies. The filter reads the type from an answer instead.
- `ui-hono`'s `server.test.ts` is rewritten and much shorter: `server.ts` went from 323 to 55 lines. Against that stand
  about 330 lines of new Java.

## Second run (2026-12-22): what was decided after the first

It settles the four points under "To decide" (their [decisions](https://github.com/svene/2026-12-06_tta/issues/88#issuecomment-7953496604)),
the dev loop and k3d. **Everything works; three additions to the design came out of it**, marked "new" below.

`./mvnw verify` passes in both variants. Playwright: 40 (plain) and 43 (openapi) specs against the jar, 39 and 42 against the
dev loop; the skipped ones belong to the other mode. The existing specs did not change.

### The decided points

1. **The Java list of Page URLs** (openapi). `PageUrlsTest` compares it with the spec both ways, and its first entry with the first
   of `pages.ts`. Planted in a copy, a missing page, a page too many and another default page each failed the build.
   `infra` must not name the app, so the filter gets the list through an interface (`PageUrls`), as `UiPageCatalog` does it
   without OpenAPI.
2. **Two error pages.** A page load of `/uiroute/OrderForm?id=999` gets the `4xx` page with status `404`, an unknown path keeps Quarkus's
   own `404`. With OpenAPI, the Contract test refused that HTML `404`, since the spec documents problem details: `ContractFilter` now skips
   `text/html` answers.
3. **The timeout of the problem texts.** With a hanging Render server a form error took 507 ms (openapi) and 508 ms (plain) instead
   of 2 s. 500 ms is enough in normal use: in the k3d run below, with six cold starts, all of the about 7,900 form errors had their
   German text.
4. **Parts of another slice** (openapi). `/overview` is a slice of its own with two placeholders, `OccupiedTables` (reservation) and
   `KitchenOrders` (order). Deep link, menu, back and forward work, and so does the re-fetch on UI events another page caused. The placeholder needs
   `hx-swap="outerHTML"`, or the component ends up inside it. The page's own route has an empty View model (`{}`). A part whose request
   fails shows the banner and stays away until the page is loaded again: the placeholder listens to no event.

### The dev loop

`npm run dev` in `ui-hono` and `quarkus:dev`; the browser is on Quarkus's port. `RenderServerDevReload` (dev profile only) polls the id on
`/health` every 500 ms. `checks/dev.mjs`, three runs after the fix below, from saving the file to the page showing it:

| Change | |
|---|---|
| a template | 547 to 645 ms |
| a message file | 452 to 498 ms |
| the browser bundle | 461 to 482 ms |
| a Java class of `inbound-http-json-vm` | the page reloads by itself, since `tsx watch` watches that directory too; the reload makes Quarkus restart |

- **New: in dev, Quarkus serves the assets from the disk** (`ui-hono/dist/dev/assets`, a route in `RenderServerDevReload`). As a resource
  directory of app-server they are served from the copy in `target/classes`, which `quarkus:dev` refreshes at most every 2 s: measured
  0.8 to 1.6 s after the rebuild. `DevReload` is faster, so the page reloaded with the old bundle and stayed on it.
- A Java class outside `inbound-http-json-vm` was not tried.

### k3d

One node, k3s 1.35.5, Traefik with TLS, one pod with two containers.

- **Behind the Ingress**, Quarkus's standard proxy settings are enough: a `Location` is `https://` with the real host, and forged
  `X-Forwarded-*` headers of the client change nothing.
- **Three rolling restarts under load**: about 16,300 pages, fragments, JSON answers and form errors, none lost, slowest 304 ms. Both
  containers have a `preStop` of 5 s.
- **The Render server crashes**: about 0.7 s of `503` pages, then the container is back. It may be back before the readiness probe notices;
  in one of two runs (the sidecar layout below) the pod left the Service, and JSON answered `503` too, for about 2 s.
- **New: the Render server needs a liveness probe.** When it hangs, the pod leaves the Service after 6 to 8 s, Quarkus included. Without a
  liveness probe it never comes back (30 s watched, no restart). With one (every 5 s, 3 failures, 10 s grace period) it was back
  after 23 s.
- **New, not needed: a sidecar container** (`initContainers` with `restartPolicy: Always`) for the Render server. It survived the same three restarts and
  showed no advantage, so the prototype keeps two ordinary containers.
- The Render server's port answers `404` through the Ingress (Quarkus has no such path), but any pod in the cluster can call it, as expected.

## Not done

- The Dockerfile's comments and the generated README still describe Hono in front.
- The static error pages are English only, as decided.
- `@RolesAllowed` per page with OpenAPI.
