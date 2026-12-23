package org.acme.shop.devsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.acme.shop.cross.htmlrender.app.UiRouteName;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks the conventions of the Playwright suite in {@code e2e-playwright} that running it cannot: every page has a
 * spec, the suite starts its own server from the settings in {@code server.ts}, a flaky test fails instead of being
 * retried, and an htmx action waits for its response without a race. The suite is explained in the end-to-end tests
 * link of the README.
 * <p>
 * The checks read the TypeScript as text, without its comments. Whether a locator could be a role, label or text,
 * whether test data survives a rerun, and why an app flag is set stay for review.
 * <p>
 * Runs with app-server as the working directory, as surefire and IDEs do for a Maven module.
 */
class PlaywrightConventionsTest {
	private static final String PKG_ROOT = "org.acme.shop";

	/** The project root: the parent of app-server. */
	private static final Path ROOT = Path.of("").toAbsolutePath().getParent();
	private static final Path E2E = ROOT.resolve("e2e-playwright");
	private static final Path SPECS = E2E.resolve("tests");
	private static final Path FEATURES = ROOT.resolve("inbound-http-json-vm/src/main/java")
		.resolve(PKG_ROOT.replace('.', '/') + "/feature");

	private static final Pattern READY_URL = Pattern.compile("\\breadyURL\\s*=\\s*`\\$\\{baseURL\\}/uiroute/(\\w+)`");
	private static final Pattern RETRIES = Pattern.compile("\\bretries\\s*:\\s*([^,\\n}]+)|--retries[=\\s]+(\\d+)");
	/** Where a test or the config names the server: a URL, a host, or the port flag. */
	private static final Pattern SERVER_ADDRESS = Pattern.compile("https?://|\\blocalhost\\b|127\\.0\\.0\\.1|quarkus\\.http\\.port=\\d");
	private static final Pattern PLAYWRIGHT_VERSION = Pattern.compile("\"@playwright/test\"\\s*:\\s*\"([^\"]*)\"");
	/** A /uiroute/ URL in a spec, as a string or an escaped regex literal, and the text right after its name. */
	private static final Pattern UIROUTE = Pattern.compile("\\\\?/uiroute\\\\?/(?:\\$\\{\\w+\\}|\\w+)(.{0,8})");
	/** {@code (\\?|$)} in a string, {@code (\?|$)} in a regex literal: the name ends at the query or the URL. */
	private static final Pattern ANCHOR = Pattern.compile("^\\((?:\\\\\\\\|\\\\)\\?\\|\\$\\)");
	private static final Set<String> IGNORED = Set.of("node_modules", "test-results", "playwright-report");

	private static Map<Path, String> specs;

	@BeforeAll
	static void beforeAll() throws IOException {
		assertTrue(Files.isDirectory(SPECS), "no " + SPECS + "; run from app-server");
		specs = new LinkedHashMap<>();
		try (Stream<Path> files = Files.list(SPECS)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".ts")).sorted().toList()) {
				specs.put(file, withoutComments(Files.readString(file)));
			}
		}
	}

	/** A page of the app is tested in the browser: feature/&lt;f&gt;/*-page.ts needs tests/&lt;f&gt;.spec.ts. */
	@Test
	void every_page_has_a_spec() throws IOException {
		List<String> problems = new ArrayList<>();
		if (Files.isDirectory(FEATURES)) {
			try (Stream<Path> files = Files.walk(FEATURES)) {
				for (Path page : files.filter(f -> f.getFileName().toString().endsWith("-page.ts")).sorted().toList()) {
					String feature = page.getParent().getFileName().toString();
					if (!Files.isRegularFile(SPECS.resolve(feature + ".spec.ts"))) {
						problems.add(ROOT.relativize(page) + " has no " + ROOT.relativize(SPECS.resolve(feature + ".spec.ts")));
					}
				}
			}
		}
		assertTrue(problems.isEmpty(), "pages without a spec; write one (the reservation spec shows how):\n"
			+ String.join("\n", problems));
	}

	/** The webServer and the dev warm-up wait for readyURL: a route that is gone never answers 2xx. */
	@Test
	void ready_url_names_a_route() {
		Matcher ready = READY_URL.matcher(withoutComments(read(E2E.resolve("server.ts"))));
		assertTrue(ready.find(), "e2e-playwright/server.ts: readyURL is no longer `${baseURL}/uiroute/<UiRouteName>`;"
			+ " point it at a page route that answers 2xx");
		Set<String> routes = new HashSet<>();
		Arrays.stream(UiRouteName.values()).forEach(route -> routes.add(route.name()));
		assertTrue(routes.contains(ready.group(1)), "e2e-playwright/server.ts: readyURL names " + ready.group(1)
			+ ", which is not in UiRouteName; point it at a page route that answers 2xx");
	}

	/** A retry or a fixed wait hides a flaky test: fix the test or the app instead. */
	@Test
	void no_retries_and_no_fixed_waits() {
		List<String> problems = new ArrayList<>();
		Map<Path, String> files = new LinkedHashMap<>();
		files.put(E2E.resolve("playwright.config.ts"), withoutComments(read(E2E.resolve("playwright.config.ts"))));
		files.put(E2E.resolve("package.json"), read(E2E.resolve("package.json")));
		files.putAll(specs);
		files.forEach((file, text) -> {
			Matcher retries = RETRIES.matcher(text);
			while (retries.find()) {
				String value = retries.group(1) != null ? retries.group(1).strip() : retries.group(2);
				if (!value.equals("0")) problems.add(ROOT.relativize(file) + ": retries " + value);
			}
		});
		specs.forEach((file, text) -> {
			if (text.contains("waitForTimeout(")) problems.add(ROOT.relativize(file) + ": waitForTimeout");
		});
		assertTrue(problems.isEmpty(), "retries above 0 or fixed waits; set retries: 0 and wait for what the test"
			+ " expects instead:\n" + String.join("\n", problems));
	}

	/** The suite starts its server; the packaged app starts fresh, so every run sees freshly seeded data. */
	@Test
	void the_suite_starts_its_own_server() {
		String config = withoutComments(read(E2E.resolve("playwright.config.ts")));
		assertTrue(Pattern.compile("(?m)^\\s*webServer\\s*:").matcher(config).find(),
			"e2e-playwright/playwright.config.ts has no webServer; restore it, so npm test starts the app");
		int jar = config.indexOf("mode === \"jar\"");
		Matcher reuse = Pattern.compile("reuseExistingServer\\s*:\\s*([^,\\n}]+)").matcher(config);
		assertTrue(jar >= 0 && reuse.find(jar) && reuse.group(1).strip().equals("false"),
			"e2e-playwright/playwright.config.ts: the jar mode must not reuse a running server;"
				+ " set its reuseExistingServer: false");
	}

	/** Ports and the readiness URL live in server.ts only, so changing one changes them all. */
	@Test
	void ports_and_urls_come_from_server_ts() throws IOException {
		List<String> problems = new ArrayList<>();
		Map<Path, String> files = new LinkedHashMap<>(specs);
		try (Stream<Path> top = Files.list(E2E)) {
			for (Path file : top.filter(f -> f.toString().endsWith(".ts") && !f.endsWith("server.ts")).sorted().toList()) {
				files.put(file, withoutComments(read(file)));
			}
		}
		files.forEach((file, text) -> SERVER_ADDRESS.matcher(text).results()
			.forEach(match -> problems.add(ROOT.relativize(file) + ": " + match.group())));
		Matcher url = Pattern.compile("(?m)^\\s*url\\s*:\\s*([^,\\n}]+)")
			.matcher(withoutComments(read(E2E.resolve("playwright.config.ts"))));
		if (!url.find() || !url.group(1).strip().equals("readyURL")) {
			problems.add("e2e-playwright/playwright.config.ts: webServer.url is not readyURL");
		}
		assertTrue(problems.isEmpty(), "server addresses outside e2e-playwright/server.ts; import baseURL, readyURL"
			+ " or the ports from there:\n" + String.join("\n", problems));
	}

	/** A range lets npm install a Playwright whose browsers the lock file and CI do not expect. */
	@Test
	void playwright_is_pinned() {
		Matcher version = PLAYWRIGHT_VERSION.matcher(read(E2E.resolve("package.json")));
		assertTrue(version.find() && version.group(1).matches("\\d+\\.\\d+\\.\\d+"),
			"e2e-playwright/package.json: pin @playwright/test to an exact version (no ^ or ~)");
	}

	/** A short action timeout points at a wrong locator; screenshot and trace explain a failure afterwards. */
	@Test
	void failures_leave_evidence() {
		String config = withoutComments(read(E2E.resolve("playwright.config.ts")));
		List<String> missing = new ArrayList<>();
		if (!Pattern.compile("\\bactionTimeout\\s*:").matcher(config).find()) missing.add("actionTimeout");
		if (!Pattern.compile("\\bscreenshot\\s*:\\s*\"only-on-failure\"").matcher(config).find()) missing.add("screenshot: \"only-on-failure\"");
		if (!Pattern.compile("\\btrace\\s*:\\s*\"retain-on-failure\"").matcher(config).find()) missing.add("trace: \"retain-on-failure\"");
		assertTrue(missing.isEmpty(), "e2e-playwright/playwright.config.ts: use lost " + String.join(", ", missing)
			+ "; restore them");
	}

	/**
	 * An htmx action's response can arrive before a wait that starts after the action: start both in one Promise.all.
	 * A /uiroute/ match ends at the name, so ReservationList does not also match ReservationListItem.
	 */
	@Test
	void htmx_responses_are_awaited_without_a_race() {
		List<String> problems = new ArrayList<>();
		specs.forEach((file, text) -> {
			Matcher wait = Pattern.compile("\\bwaitForResponse\\(").matcher(text);
			while (wait.find()) {
				int all = text.lastIndexOf("Promise.all(", wait.start());
				if (all < 0 || text.lastIndexOf(';', wait.start()) > all) {
					problems.add(ROOT.relativize(file) + ":" + line(text, wait.start()) + ": waitForResponse outside Promise.all");
				}
			}
			Matcher route = UIROUTE.matcher(text);
			while (route.find()) {
				if (!ANCHOR.matcher(route.group(1)).find()) {
					problems.add(ROOT.relativize(file) + ":" + line(text, route.start()) + ": unanchored " + route.group());
				}
			}
		});
		assertTrue(problems.isEmpty(), "htmx waits that can race or match the wrong route; start waitForResponse in"
			+ " Promise.all with the action, and end a /uiroute/ match with (\\\\?|$):\n" + String.join("\n", problems));
	}

	/** What npm and Playwright write is not source. */
	@Test
	void node_and_report_dirs_are_git_ignored() {
		Set<String> ignored = new HashSet<>();
		for (Path file : List.of(ROOT.resolve(".gitignore"), E2E.resolve(".gitignore"))) {
			if (!Files.isRegularFile(file)) continue;
			read(file).lines().map(String::strip)
				.map(entry -> entry.replaceFirst("^/", "").replaceFirst("^e2e-playwright/", "").replaceFirst("/$", ""))
				.forEach(ignored::add);
		}
		List<String> missing = IGNORED.stream().filter(dir -> !ignored.contains(dir)).sorted().toList();
		assertTrue(missing.isEmpty(), "not git-ignored: " + missing + "; add them to e2e-playwright/.gitignore");
	}

	/** The README's architecture overview leads to how the suite is meant to be run and written. */
	@Test
	void end_to_end_guide_stays_linked_from_the_architecture_section() {
		Matcher section = Pattern.compile("(?ms)^## Architecture$(.*?)(?=^## |\\z)").matcher(read(ROOT.resolve("README.md")));
		assertTrue(section.find() && section.group(1).contains("/docs/techniques/e2e-testing/README.md)"),
			"README.md's ## Architecture section no longer links the end-to-end tests guide; restore the link");
	}

	private static int line(String text, int index) {
		return (int) text.substring(0, index).chars().filter(c -> c == '\n').count() + 1;
	}

	/** Block comments and whole-line {@code //} comments: their examples are not code. */
	private static String withoutComments(String text) {
		return text.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
	}

	private static String read(Path file) {
		assertTrue(Files.isRegularFile(file), ROOT.relativize(file) + " is missing");
		try {
			return Files.readString(file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
