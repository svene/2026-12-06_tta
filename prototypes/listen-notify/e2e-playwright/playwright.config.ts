import path from "node:path";
import {defineConfig, devices} from "@playwright/test";
import {baseURL, mode, port, readyURL} from "./server";

// -D flags for the app under test, e.g. to switch off scheduled jobs that would change data mid-test. The restaurant
// decides a request after this delay (3 s by default): short, so the suite does not wait for it.
const appFlags = "-Drestaurant.confirm-delay=1s";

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
	// The five tables and their guests live in the app's memory and are shared by every test: one test at a time.
	workers: 1,
	use: {
		baseURL,
		// The specs read English texts, whatever the language of the machine.
		locale: "en-US",
		// An action that cannot happen within 3 s points at a wrong locator, not a slow app.
		actionTimeout: 3_000,
		screenshot: "only-on-failure",
		trace: "retain-on-failure",
	},
	projects: [{name: "chromium", use: {...devices["Desktop Chrome"]}}],
	webServer: {
		...webServer,
		url: readyURL,
		cwd: root,
		timeout: 240_000,
		stderr: "pipe",
	},
});
