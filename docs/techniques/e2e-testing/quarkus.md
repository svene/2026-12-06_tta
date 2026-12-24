# End-to-end testing with Quarkus

How the [end-to-end testing Technique](README.md) is realised with Quarkus and Maven. A project the tta Scaffolder made with `playwright=true` (which needs an HTML UI, such as `ui=htmx-hono`) has all of this in `e2e-playwright/` at the project root, next to the Maven modules. It is not a module of the Maven reactor ([Quarkus + Maven: Modules](../../architecture/quarkus-maven.md#modules)).

## The files

| File | Role |
|---|---|
| `package.json`, `package-lock.json` | `@playwright/test` and `@types/node` pinned exactly; scripts `test`, `test:headed`, `install:browsers` (`playwright install chromium`) |
| `server.ts` | `E2E_SERVER` → `mode`, `baseURL`, `readyURL`; the ports, `E2E_PORT` → `port` |
| `playwright.config.ts` | `webServer` per mode, `retries: 0`, `actionTimeout: 3_000`, screenshot and trace on failure, `appFlags` for `-D` flags |
| `global-setup.ts` | dev mode only: absorbs a reused dev server's live reload before the first test |
| `tests/*.spec.ts` | `reservation.spec.ts`, and with Kafka `order.spec.ts` |
| `tsconfig.json` | strict, `noEmit`, `types: ["node"]` |
| `.gitignore` | `node_modules/`, `test-results/`, `playwright-report/`, `blob-report/` |

Run it from `e2e-playwright/`: `npm ci`, `npm run install:browsers`, `npm test`. `E2E_SERVER=jar` or `E2E_SERVER=dev` picks the other mode. The first `npm test` builds the whole project before the browser starts; dev mode with Kafka needs Docker or Podman for Dev Services. `./mvnw verify` does not run the suite.

## The two modes

`server.ts` is the one place for the server:

```ts
const modes = ["jar", "dev"] as const;
export type Mode = (typeof modes)[number];

const requested = process.env.E2E_SERVER ?? "jar"; // "dev" in a project with Kafka
if (!(modes as readonly string[]).includes(requested)) {
	throw new Error(`E2E_SERVER=${requested}: expected one of ${modes.join(", ")}`);
}
export const mode = requested as Mode;

// E2E_PORT moves the app under test off its usual port, for example to run the suites of two
// projects side by side. The config starts the app on the port read here, so the two always match.
function portFrom(name: string, usual: number): number {
	const value = process.env[name];
	if (value === undefined) {
		return usual;
	}
	const port = Number(value);
	if (!Number.isInteger(port) || port < 1 || port > 65535) {
		throw new Error(`${name}=${value}: expected a port number`);
	}
	return port;
}

export const JAR_PORT = 8089;
export const DEV_PORT = 8080; // quarkus.http.port of the dev profile
export const port = portFrom("E2E_PORT", mode === "jar" ? JAR_PORT : DEV_PORT);

export const baseURL = `http://localhost:${port}`;
// Answers 2xx once the app is up: the webServer and the dev warm-up wait for it.
export const readyURL = `${baseURL}/uiroute/RestaurantPage`;
```

- **`jar`** (the default without Kafka): `./mvnw -B -q package -DskipTests`, then `java -Dquarkus.http.port=${port} -jar app-server/target/quarkus-app/quarkus-run.jar`, never reused. Every run gets a fresh app and fresh seed data; the port is 8089, so a dev server on 8080 is left alone.
- **`dev`** (the default with Kafka): `./mvnw -B -q install -DskipTests`, then `./mvnw -B quarkus:dev -pl app-server -Ddebug=false -Dquarkus.console.enabled=false -Dquarkus.analytics.disabled=true -Dquarkus.http.port=${port}`, reused outside CI. Needed when the app relies on Dev Services: the packaged jar runs the prod profile and cannot start without a configured broker or database (for the jar, `kafka.bootstrap.servers` must point at a broker).

If the project sets `quarkus.http.port` for dev, `DEV_PORT` follows it. `E2E_PORT` overrides the port of either mode; the Scaffolder's `bin/matrix -j N` uses it to run several projects' suites at once. With hono-in-front, the browser talks to the Front server on `port` and `E2E_QUARKUS_PORT` moves the Quarkus behind it (`quarkusPort`, defaults 8090 for the jar and 8080 for dev; the Front server is on 3000 in dev). If the page `readyURL` names is renamed or deleted, `readyURL` points at another page route that answers 2xx.

## The config

```ts
// -D flags for the app under test, e.g. to switch off scheduled jobs that would change data mid-test.
const appFlags = "";

const root = path.join(__dirname, "..");

const webServer =
	mode === "jar"
		? {
				command:
					`./mvnw -B -q package -DskipTests && ` +
					`java -Dquarkus.http.port=${port} ${appFlags} -jar app-server/target/quarkus-app/quarkus-run.jar`,
				reuseExistingServer: false,
			}
		: {
				command:
					`./mvnw -B -q install -DskipTests && ` +
					`./mvnw -B quarkus:dev -pl app-server -Ddebug=false -Dquarkus.console.enabled=false ` +
					`-Dquarkus.analytics.disabled=true -Dquarkus.http.port=${port} ${appFlags}`,
				reuseExistingServer: !process.env.CI,
			};

export default defineConfig({
	testDir: "tests",
	// A reused dev server live-reloads on its first request; global-setup absorbs that before the tests start.
	globalSetup: mode === "dev" ? "./global-setup.ts" : undefined,
	forbidOnly: !!process.env.CI,
	// A flaky test is a bug in the test or the app: fix it rather than retry it.
	retries: 0,
	use: {
		baseURL,
		// The specs find elements by their English texts.
		locale: "en-US",
		// An action that cannot happen within 3 s points at a wrong locator, not a slow app.
		actionTimeout: 3_000,
		screenshot: "only-on-failure",
		trace: "retain-on-failure",
	},
	projects: [{name: "chromium", use: {...devices["Desktop Chrome"]}}],
	webServer: {...webServer, url: readyURL, cwd: root, timeout: 240_000, stderr: "pipe"},
});
```

What the dev-mode flags are for:

- **Build first, then start.** `install` runs before `quarkus:dev`, so the dev server starts on finished classes. Building after the server is up replaces the classes under it and forces a live reload; two overlapping reloads broke the supermarket demo (`ClassCastException`, mass timeouts).
- **`-Dquarkus.console.enabled=false`** keeps the interactive dev console from blocking when Playwright starts the process without a terminal.
- **`-Dquarkus.analytics.disabled=true`** suppresses the first-run analytics prompt.
- **`timeout: 240_000`** covers the build plus the start.

`appFlags` takes the `-D` flags that switch background jobs off, one comment each. The supermarket demo's, as an illustration:

```ts
// Automatic replenishment and supplier orders would race with the tests' own stock changes.
" -Dinventory.demand-period=off -Dinventory.auto-replenishment.enabled=false -Dinventory.auto-purchasing.enabled=false"
// The DC is not seeded: the tests expect an empty inventory after their reset.
+ " -Dinventory.dc-seed.enabled=false"
// Supplier deliveries and DC shipments arrive right away, as the tests wait for them.
+ " -Dsupplier-stub.lead-time=0s -Dcarrier-stub.transit-time=0s"
// No simulated store customers: only the tests move stock.
+ " -Dcashpoint-stub.tick=off"
// An online cart expires after a few seconds, so a test can watch it.
+ " -Dcart.online.reservation-time=6s -Dcart.online.expiry-check=1s"
```

A reused dev server started by hand needs the same flags, or the background jobs make the assertions flaky.

## The dev-mode warm-up

A reused dev server recompiles changed sources itself, but live-reloads (about 13 s in the supermarket demo) only on the next HTTP request. Without a warm-up the first tests send that request and fail with `ERR_EMPTY_RESPONSE`. `global-setup.ts` polls `readyURL` until it has answered OK for 2.5 s in a row:

```ts
const WARM_UP_TIMEOUT_MS = 90_000;
// Quarkus scans for changes at most every 2 s, so OKs within a shorter window may all come before the scan that
// triggers the reload.
const OK_STREAK_MS = 2_500;
const POLL_INTERVAL_MS = 250;

export default async function globalSetup() {
	const deadline = Date.now() + WARM_UP_TIMEOUT_MS;
	let streakStart: number | undefined;
	while (streakStart === undefined || Date.now() - streakStart < OK_STREAK_MS) {
		if (Date.now() > deadline) {
			throw new Error(`${readyURL} did not answer OK for ${OK_STREAK_MS} ms within ${WARM_UP_TIMEOUT_MS} ms`);
		}
		let ok = false;
		try {
			ok = (await fetch(readyURL)).ok;
		} catch {
			// The reload dropped the connection: the streak starts over.
		}
		streakStart = ok ? (streakStart ?? Date.now()) : undefined;
		await new Promise((resolve) => setTimeout(resolve, POLL_INTERVAL_MS));
	}
}
```

The 2 s is Quarkus's `HOT_REPLACEMENT_INTERVAL` in `VertxHttpHotReplacementSetup`. A fresh server needs no warm-up: the build ran before it started.

## Seed data

In jar mode the app starts with a fresh database each run. Data the tests rely on is seeded deterministically: fixed rows, or a fixed random seed (the hono repo re-seeded an in-memory H2 through its `DBInitializer` with Faker seed `0`, so its first person was always "Jackie Rau"). In dev mode with a persistent database (the supermarket demo's Postgres), only unique names per run keep tests apart.

## Enforcement

`PlaywrightConventionsTest` in `app-server/src/test/java/<pkg>/devsupport/` (from tta 0.7) reads the suite as text, without its comments, and fails `./mvnw verify` on the rows marked "yes" in [What enforces them](README.md#what-enforces-them):

| Test | Checks |
|---|---|
| `every_page_has_a_spec` | each `feature/<f>/*-page.ts` in `inbound-http-json-vm` has `tests/<f>.spec.ts` |
| `ready_url_names_a_route` | `readyURL` is `` `${baseURL}/uiroute/<name>` `` and `<name>` is a constant of `UiRouteName` |
| `no_retries_and_no_fixed_waits` | no `retries` other than `0` (config, `package.json`, specs, `--retries`), no `waitForTimeout(` in a spec |
| `the_suite_starts_its_own_server` | a `webServer` entry, and `reuseExistingServer: false` in the jar branch |
| `ports_and_urls_come_from_server_ts` | no `http(s)://`, `localhost`, `127.0.0.1` or `quarkus.http.port=<n>` outside `server.ts`; `webServer.url` is `readyURL` |
| `playwright_is_pinned` | `@playwright/test` is `x.y.z` |
| `failures_leave_evidence` | `actionTimeout`, `screenshot: "only-on-failure"`, `trace: "retain-on-failure"` |
| `htmx_responses_are_awaited_without_a_race` | every `waitForResponse(` sits in a `Promise.all(` of the same statement; every `/uiroute/<name>` in a spec ends with `(\?|$)` |
| `node_and_report_dirs_are_git_ignored` | `node_modules`, `test-results`, `playwright-report` in the root or the suite's `.gitignore` |
| `end_to_end_guide_stays_linked_from_the_architecture_section` | the README's `## Architecture` section links `development.md#end-to-end-tests` |

It runs with `app-server` as the working directory, as Surefire and IDEs do for a Maven module, and finds the project root as its parent.

## The tta Scaffolder

`./ttaw diff --add playwright` gives the patch for an existing project; the playwright skill applies it with judgment (specs adapted to renamed pages, test values adapted to the project's own validation rules, never the rule weakened) and runs the checklist. Its README links the hono repo's [development.md "End-to-end tests"](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/development.md#end-to-end-tests) from `## Architecture`. The workflow stays with the skill.

## Sources

- the tta Scaffolder's [playwright templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/playwright) @60e0702;
- the [playwright skill](https://github.com/svene/2026-11-17_ai-skills/tree/544d9fe/plugins/tta/skills/playwright) @544d9fe: SKILL.md, PROVENANCE.md;
- the supermarket demo @07dadee: [`e2e-playwright/playwright.config.ts`, `global-setup.ts`](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/e2e-playwright), README "Running the Playwright end-to-end tests";
- the hono repo @5b8da7f: [development.md "End-to-end tests"](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/development.md#end-to-end-tests).
