# Findings: Hono behind (issue #88)

2026-12-22. **The design holds.** All four criteria pass, without and with OpenAPI. Four points need a decision before
the ADR and the Technique are written (below).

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

## Not done

- `DevReload` and the dev loop (point 9), and k3d: they wait for the Technique. `npm run dev` is removed, and the
  Playwright suite runs in jar mode only.
- `kubernetes/deployment.yaml`, the Dockerfile's comments and the generated README still describe Hono in front.
- The static error page is English only.
