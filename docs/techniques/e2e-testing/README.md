# End-to-end testing

A [Technique](../../../GLOSSARY.md#the-architecture): tests that drive the running system through a real browser, as a user would. They own what only a browser can see: what htmx swaps, which request fires, what the user reads. Everything else stays in the tests of the [architecture's testing table](../../architecture/README.md#testing): the core in unit tests, the adapters against the booted system.

The tool is Playwright with TypeScript (`@playwright/test`), Chromium only. The rules below hold for any browser tool; the code shows Playwright. How Quarkus and Maven realise it: [End-to-end testing with Quarkus](quarkus.md).

## What it is

A suite of its own, outside the build of the system:

| Piece | What it does |
|---|---|
| the project | an npm project with `@playwright/test` pinned exactly; `npm test` runs the suite, `npm run test:headed` shows the browser, `npm run install:browsers` installs Chromium |
| the server settings | one file (`server.ts`) that says which server the suite runs against: its mode, `baseURL`, and `readyURL`, a page that answers 2xx once the app is up |
| the config | starts the server before the tests (Playwright's `webServer`), waits for `readyURL`, and keeps a screenshot and a trace of each failure |
| the specs | one per page or flow, named after it (`reservation.spec.ts`) |

```mermaid
flowchart LR
    subgraph suite["e2e-playwright (npm)"]
        C[config] --> S[server.ts]
        T[specs] --> S
    end
    C -- "build, start, wait for readyURL" --> A[the running system]
    B[Chromium] -- "HTTP: pages, Component routes, Actions" --> A
    T -- drives --> B
```

## Where it sits in TTA

Outside all three panels. The suite is an end-to-end test module, one of the [Module kinds](../../../GLOSSARY.md#structure) that are not part of the system: `e2e-<tool>`, here `e2e-playwright/`, at the project root next to the system's modules ([Modules](../../architecture/README.md#modules)). It shares no code with the system. Its contract is what the user sees and what goes over HTTP: headings, labels, buttons, and the [Component routes](../../../GLOSSARY.md#ui) it waits for.

The system's own build does not run it. The build stays fast and needs no browser; the suite is run on its own, before a merge and in CI. Running it inside the build's integration-test phase is possible (with Maven, `frontend-maven-plugin`); set that up only when a project asks for it.

## Rules

### The server

1. **The suite starts its own server.** `npm test` builds the system and starts it, then waits for `readyURL`. Nobody starts anything by hand first.
2. **Fresh data per run where the system allows it.** The default starts the packaged application on a port of its own and never reuses a running one: every run gets freshly seeded data, and a developer's running server is left alone. A system that cannot start packaged without its infrastructure (a broker or database that only the dev mode provides) runs in dev mode instead, reusing a running dev server outside CI. [With Quarkus](quarkus.md#the-two-modes) names both modes.
3. **Ports and the readiness URL live in one file.** Specs use relative URLs against `baseURL`; nothing else names a host or a port.
4. **Background jobs off.** Anything that changes data by itself (schedulers, simulators, automatic replenishment, surrogates that send on a timer) is switched off by flags passed to the server, each with a comment saying why. Delays the tests wait for are set to zero.

### Making a failure mean something

5. **No retries, no sleeps.** `retries: 0`, in CI too, and no `waitForTimeout`. A flaky test waits for the wrong thing; find the event it should wait for. A retry hides the flake.
6. **Failures leave evidence.** `actionTimeout: 3_000`: an action that cannot happen in 3 s points at a wrong locator, not a slow app (the default is no limit, which burns the whole test timeout). `screenshot: "only-on-failure"` and `trace: "retain-on-failure"` explain a red run afterwards.
7. **The tool's version is pinned exactly.** A range lets npm install a Playwright whose browsers the lock file and CI do not expect.

### Specs

8. **Locators by role**, as the user perceives the page: `getByRole`, `getByLabel`, `getByText`. A CSS or id selector is for an element without a role, like `#error-banner`. The names are the texts of one language, so the configuration sets the browser's `locale` explicitly, to English (`en-US`), instead of relying on the runner's default. With [i18n](../i18n/README.md#testing), one spec of its own covers one translated language; the others stay English.
9. **Web-first assertions**: `await expect(locator).toBeVisible()`, `toHaveText`, `toHaveCount` retry until they pass. An effect that arrives later than the next render (a Kafka consumer, a scheduled job, an outbound call, a server-sent event) gets a longer wait: `expect.poll(() => …, {timeout: 15_000})` for a value, or `toBeVisible({timeout: 30_000})` for an element. The test timeout stays above the longest such wait.
10. **Data that survives a rerun.** Tests within one run share the data, run in parallel workers, and a reused dev server keeps it across runs. A test that creates data names it uniquely (`` `Ada ${Date.now()}` ``) and asserts only on its own rows. Data the tests rely on is seeded deterministically (fixed rows, or a fixed random seed). Data the app does not create on start comes through the app's own API or UI, in the test itself.
11. **Nothing global.** A test does not reset or wipe shared data: the other spec files run at the same time. Where a destructive action must be tested, answer its request in the browser (`page.route`) and leave what it deletes to a test against the booted system. The exception is a small fixed resource that every test needs, such as the five tables of the Scaffolder's restaurant: there the suite runs with `workers: 1`, and each test first frees the resource through the UI.

### htmx

An htmx page answers an action with requests the test cannot see in the DOM until they land:

12. **Pair the wait with the action**, so a fast response cannot slip by before the wait starts:
    ```ts
    await Promise.all([
        page.waitForResponse((r) => uiroute("ReservationList").test(r.url())),
        page.getByRole("button", {name: "Add"}).click(),
    ]);
    ```
13. **Anchor route matches**, so `ReservationList` does not also match `ReservationListItem`:
    ```ts
    const uiroute = (name: string) => new RegExp(`/uiroute/${name}(\\?|$)`);
    ```
14. **Wait for the load-triggered fragment.** With [htmx + Hono](../htmx-hono/README.md) `index.html` is an empty shell; `goto("/")` returns before the page arrives. A `goto<Page>` helper waits for a heading of the page itself:
    ```ts
    async function gotoReservations(page: Page) {
        await page.goto("/");
        await expect(page.getByRole("heading", {name: "Reservations"})).toBeVisible();
    }
    ```
15. **Assert absence after the request.** "Nothing was swapped" means something only once the response has arrived: wait for it (with `r.status() === 500` on a failure path), then assert `toHaveCount(0)`.
16. **Failure paths through `page.route`.** `route.fulfill({status: 500, …})` on a Component route tests the `5xx` banner without breaking the app:
    ```ts
    await page.route(uiroute("ReservationList"), (route) =>
        route.fulfill({status: 500, contentType: "text/html", body: "<h1>Internal Server Error</h1>"}));
    ```

### What enforces them

`PlaywrightConventionsTest`, in the system's build, reads the suite as text and checks what running it cannot ([with Quarkus: Enforcement](quarkus.md#enforcement)). The rest is review. The checklist:

| # | Check | Severity | Enforced |
|---|---|---|---|
| 1 | a page of the system without a spec: major for a page the tta Scaffolder generated (restore its spec), minor for a page of the project's own | major / minor | yes |
| 2 | `readyURL` names a route that no longer exists | major | yes |
| 3 | `retries` above 0 anywhere, CI included (`process.env.CI ? 2 : 0` is a finding), or a `waitForTimeout` in a spec | major | yes |
| 4 | no `webServer`, or the packaged mode reuses a running server | major | yes |
| 5 | ports or the readiness URL outside `server.ts` | minor | yes |
| 6 | `@playwright/test` not pinned to an exact version | minor | yes |
| 7 | `actionTimeout`, `screenshot: "only-on-failure"` or `trace: "retain-on-failure"` missing | minor | yes |
| 8 | a server flag without a comment saying why | minor | review |
| 9 | a locator by CSS or XPath where a role, label or text would do | minor | review |
| 10 | an htmx action whose `waitForResponse` starts after the action instead of in `Promise.all` with it, or an unanchored `/uiroute/` match | minor | yes |
| 11 | an assertion on data another test or a rerun can change, without a unique run ID | minor | review |
| 12 | `node_modules/`, `test-results/`, `playwright-report/` not git-ignored, or committed | minor | part: git-ignored; review: committed |
| 13 | the project's README does not link how to run the suite | minor | yes |

## Applying it to a new feature

A new page or flow gets a spec:

1. **Read the feature slice**: the Receiver behind each URL, the data it shows, what a write changes.
2. **Write `tests/<feature>.spec.ts`** by the rules above. The reservation spec is the worked example; follow its shape: a `goto<Page>` helper, one test per behaviour (the page renders, invalid input re-renders the form with its errors and values, a write re-fetches what it changed, a `5xx` shows the banner). For an effect that arrives later, the order spec (Kafka and server-sent events) is the example.
3. **Switch off** any background job the feature adds that changes data by itself (rule 4).
4. **Run it**: `npm test -- tests/<feature>.spec.ts`, then the whole suite with `npm test`. Done when both are green and the spec goes red when the behaviour it checks is broken: break it once by hand, then restore it.

## Testing

The suite is the test. Its own conventions are checked by `PlaywrightConventionsTest` in the system's build. A red spec is either a page that changed (adapt the spec) or a real bug the suite found (fix the app); decide which before touching the spec.

A behaviour that a test against the booted system can check (a status code, an envelope, an event header) is checked there, not here: it is faster, needs no browser, and fails closer to the cause. The suite checks what only the browser shows: the template rendered from the envelope, the swap, the re-fetch after an `HX-Trigger`, the banner.

## Trade-offs

- **A suite outside the build, not a Maven test.** The build stays fast and browser-free; the price is a second command to remember and a Node toolchain on the machine and in CI.
- **The packaged application by default, not the dev server.** Fresh data and no clash with a running dev server; the price is a full build before each run. Dev mode is kept for systems whose infrastructure only exists there.
- **No retries.** A red run is a bug in the test or the app. The price: a genuinely flaky environment fails the build until the cause is found.
- **Chromium only.** One browser to install and keep in step; htmx and the extension use nothing browser-specific. A project that must support another engine adds a project to the config.
- **Mocked failures, not broken servers.** `page.route` tests the banner without a fault-injection switch in the app. It tests the browser's reaction, not the server's failure, which the booted-system tests cover.
- **The conventions test reads TypeScript as text.** It is cheap and runs in the existing build, but it is a pattern match: it can be fooled, and some rules stay for review.

### How it got here

Two suites came first:

- **The supermarket demo** (2026) ran Playwright against `quarkus:dev` with Dev Services (Postgres, MongoDB, Kafka in Docker). It brought: building before the dev server starts (building after it replaced the classes under the running server and forced a live reload; two overlapping reloads broke the app with `ClassCastException` and mass timeouts), reusing a running dev server outside CI, the warm-up that absorbs a reused server's live reload, the `-D` flags against background jobs with a comment each, `retries: 0`, `actionTimeout: 3_000`, a test timeout of 20 s above its 15 s `expect.poll` waits, `RUN_ID = Date.now()` against the persistent database, and the reset answered by `page.route` because a real reset would wipe the other spec files' data.
- **The hono repo** (2026) packaged the app and started a fresh jar before every run, with an in-memory database re-seeded from a fixed random seed, so the tests could rely on its first person. It brought the jar mode, the `gotoApp` helper that waits for the load-triggered render, and the `/uiroute/{name}` routes. It retried twice on CI.

The tta Scaffolder's playwright option and the playwright skill (decided in the skills repo's issue #10) took both over, changing:

- both modes in one config, chosen by `E2E_SERVER`, with `server.ts` holding the ports and the readiness URL;
- the default: the jar, or dev mode when the app has Kafka, whose broker comes from Dev Services;
- the jar on port 8089 instead of 8080, so a running dev server is left alone; later (tta 0.16) `E2E_PORT` to move either mode's port, so suites of several projects run at once;
- `./mvnw -B` instead of `mvn`, and no separate bundle build, since htmx + Hono's bundle builds inside the Maven package;
- no retries anywhere; screenshot and trace on failure; Chromium only; no HTML reporter;
- exact versions for `@playwright/test` and `@types/node` (both sources used `^` ranges);
- new specs, `reservation.spec.ts` and with Kafka `order.spec.ts`, with paired waits, anchored routes and the `5xx` path through `page.route`; neither source's specs were copied;
- `PlaywrightConventionsTest` (tta 0.7) to check the rules a run cannot.

## Sources

- the [playwright skill](https://github.com/svene/2026-11-17_ai-skills/tree/544d9fe/plugins/tta/skills/playwright) @544d9fe: SKILL.md "The technique", step 4's checklist, `references/writing-specs.md`, `references/conformance-check.md`, PROVENANCE.md;
- the tta Scaffolder's [playwright templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/playwright) @60e0702: `server.ts`, `playwright.config.ts`, `global-setup.ts`, `package.json`, the specs, `PlaywrightConventionsTest`;
- the supermarket demo @07dadee: README "Running the Playwright end-to-end tests", [`e2e-playwright/`](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/e2e-playwright) (config, global setup, specs);
- the hono repo @5b8da7f: [development.md "End-to-end tests"](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/development.md#end-to-end-tests), [`playwright/`](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/tree/5b8da7f/playwright).
