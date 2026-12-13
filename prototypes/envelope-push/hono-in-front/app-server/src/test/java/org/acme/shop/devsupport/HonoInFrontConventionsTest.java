package org.acme.shop.devsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.acme.shop.cross.htmlrender.app.UiPage;
import org.acme.shop.cross.htmlrender.app.UiRouteName;
import com.tngtech.archunit.ArchConfiguration;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks the conventions of Hono in front that the TypeScript compiler cannot: the templates of
 * {@code inbound-http-json-vm} take every URL, event name and view model type from the Java side; the Front server
 * ({@code ui-hono}) names no page or route itself, takes the Page table from the Java {@code UiPage} enum, and puts no
 * View model data into HTML unescaped; a component's {@code /uiroute/} URL never lands in the address bar; Quarkus
 * serves no page or asset any more. The architecture is explained in the Hono in front links of the README.
 * <p>
 * The TypeScript checks read the sources as text: an {@code hx-*} attribute is found in a template string, not in
 * markup built some other way. The class scan is set up as in {@code ArchitectureTest}: project JARs included,
 * third-party classes only by name.
 * <p>
 * Runs with app-server as the working directory, as surefire and IDEs do for a Maven module.
 */
class HonoInFrontConventionsTest {
	private static final String PKG_ROOT = "org.acme.shop";
	private static final String PKG_ROOT_PATH = "/" + PKG_ROOT.replace('.', '/') + "/";

	/** The project root: the parent of app-server. */
	private static final Path ROOT = Path.of("").toAbsolutePath().getParent();
	private static final Path MODULE = ROOT.resolve("inbound-http-json-vm");
	private static final Path SOURCES = MODULE.resolve("src/main/java");
	private static final Path HTMLRENDER = SOURCES.resolve(PKG_ROOT.replace('.', '/') + "/cross/htmlrender");
	private static final Path UI = ROOT.resolve("ui-hono");
	private static final Path SHELL = UI.resolve("src/shell.ts");
	private static final Path ATTRS = HTMLRENDER.resolve("infra/attrs.ts");

	/** An attribute value in a template: {@code ${...}} expressions (which may hold quotes) and plain text. */
	private static final String VALUE = "\"((?:\\$\\{[^}]*\\}|\\$(?!\\{)|[^\"$])*)\"";
	private static final Pattern MUTATION_ATTRIBUTE = Pattern.compile("hx-(post|put|patch|delete)\\s*=\\s*" + VALUE);
	private static final Pattern GET_ATTRIBUTE = Pattern.compile("hx-get\\s*=\\s*" + VALUE);
	private static final Pattern TRIGGER_ATTRIBUTE = Pattern.compile("hx-trigger\\s*=\\s*" + VALUE);
	private static final Pattern PUSH_URL_ATTRIBUTE = Pattern.compile("hx-(?:push|replace)-url\\s*=\\s*" + VALUE);
	private static final Pattern API_CALL = Pattern.compile("\\s*\\$\\{\\s*(\\w+Api)\\.(\\w+)\\([^}]*\\)\\s*\\}\\s*");
	private static final Pattern ROUTE_URL = Pattern.compile("\\s*\\$\\{\\s*(nameUrl|nameIdUrl)\\([^}]*\\)\\s*\\}\\s*");
	private static final Pattern API_CLIENT = Pattern.compile("export\\s+const\\s+(\\w+)\\s*=\\s*new\\s+(\\w+)Client\\s*\\(");
	private static final Pattern VM_TYPE = Pattern.compile(
		"(?m)^\\s*(?:export\\s+)?(?:declare\\s+)?(?:type|interface)\\s+(\\w*VM)\\b");
	/** {@code String(} on a template result: a Hono {@code html`...`} or a component call like {@code Page(vm)}. */
	private static final Pattern STRINGIFIED_TEMPLATE = Pattern.compile("\\bString\\(\\s*(?:html\\s*`|[A-Z]\\w*\\s*\\()");
	/** A start tag in a template; {@code ${...}} expressions may hold a {@code >}. */
	private static final Pattern TAG = Pattern.compile("<[a-zA-Z][\\w-]*\\b(?:\\$\\{[^}]*\\}|[^>])*>");
	private static final Pattern FORM_TAG = Pattern.compile("<form\\b(?:\\$\\{[^}]*\\}|[^>])*>");
	private static final Pattern NO_SWAP = Pattern.compile("hx-swap\\s*=\\s*\"none\"");
	private static final Pattern RAW_CALL = Pattern.compile("\\braw\\(\\s*([^)]*?)\\s*\\)");
	private static final Pattern SCRIPT = Pattern.compile("<script\\b([^>]*)>");
	private static final Pattern STYLESHEET_HREF = Pattern.compile("<link\\b[^>]*\\bhref\\s*=\\s*\"([^\"]*)\"[^>]*>");
	private static final Pattern VENDORED_BULMA = Pattern.compile("\\$\\{assets\\}/(css/bulma/[^/]+/bulma(\\.min)?\\.css)");
	private static final Pattern STRING_LITERAL = Pattern.compile("\"([^\"\\\\\\n]*)\"|'([^'\\\\\\n]*)'|`([^`$\\\\]*)`");
	private static final Pattern EXECUTION = Pattern.compile("(?s)<execution>(.*?)</execution>");
	private static final Pattern PHASE = Pattern.compile("<phase>\\s*([\\w-]+)\\s*</phase>");

	private static final Set<String> HTTP_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");
	private static final String RESPONSE = "jakarta.ws.rs.core.Response";
	/** What shell.ts may hand to raw(): HTML the Front server rendered itself, and its own dev reload script. */
	private static final Set<String> SHELL_RAW_ARGUMENTS = Set.of("options.fragment", "DEV_RELOAD");
	/** The Maven default lifecycle up to verify: typecheck bound to a later phase does not run in ./mvnw verify. */
	private static final List<String> PHASES_UP_TO_VERIFY = List.of("validate", "initialize", "generate-sources",
		"process-sources", "generate-resources", "process-resources", "compile", "process-classes",
		"generate-test-sources", "process-test-sources", "generate-test-resources", "process-test-resources",
		"test-compile", "process-test-classes", "test", "prepare-package", "package", "pre-integration-test",
		"integration-test", "post-integration-test", "verify");

	private static final ImportOption EXCLUDE_THIRD_PARTY_JARS =
		location -> !location.isJar() || location.contains(PKG_ROOT_PATH);

	static JavaClasses importedClasses;
	/** Every hand-written TypeScript file of inbound-http-json-vm (generated/ excluded), without comments. */
	static Map<Path, String> templates;
	/** Every TypeScript file of the Front server and its browser bundle (ui-hono's src/ and browser/), without comments. */
	static Map<Path, String> front;

	@BeforeAll
	static void beforeAll() throws IOException {
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForMemberTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForAccessToTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForSupertypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForEnclosingTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForGenericSignatureTypes", "0");

		importedClasses = new ClassFileImporter(List.of(
			ImportOption.Predefined.DO_NOT_INCLUDE_TESTS,
			EXCLUDE_THIRD_PARTY_JARS,
			new ExcludeExternalSurrogates()
		)).importPackages(PKG_ROOT);

		assertTrue(Files.isDirectory(HTMLRENDER), "no " + HTMLRENDER + "; run from app-server");
		assertTrue(Files.isDirectory(UI.resolve("src")), "no " + UI.resolve("src") + "; run from app-server");
		templates = typeScriptIn(SOURCES);
		front = new HashMap<>();
		front.putAll(typeScriptIn(UI.resolve("src")));
		front.putAll(typeScriptIn(UI.resolve("browser")));
	}

	/** Checks the Page table against the Java UiPage enum: without it a missing page shows only at runtime. */
	@Test
	void pages_are_checked_against_the_page_enum() {
		Path pages = UI.resolve("src/pages.ts");
		assertTrue(Pattern.compile("\\bsatisfies\\s+Record<\\s*UiPage\\s*,\\s*PageEntry\\s*>")
				.matcher(withoutComments(read(pages))).find(),
			ROOT.relativize(pages) + " lost `satisfies Record<UiPage, PageEntry>` after the Page table; restore it,"
				+ " so a page or route renamed in Java breaks tsc --noEmit");
	}

	/** Checks the route keys against the Java UiRouteName enum, as for htmx + Hono. */
	@Test
	void routes_are_checked_against_the_route_names() {
		Path routes = HTMLRENDER.resolve("app/routes.ts");
		assertTrue(Pattern.compile("\\bsatisfies\\s+Record<\\s*UiRouteName\\s*,\\s*RouteDefinition\\s*>")
				.matcher(withoutComments(read(routes))).find(),
			ROOT.relativize(routes) + " lost `satisfies Record<UiRouteName, RouteDefinition>` after `routes`; restore it,"
				+ " so a missing or misspelled route breaks tsc --noEmit");
	}

	/**
	 * The Front server takes every Page URL and route name from the generated Page table: one written in ui-hono drifts
	 * from the Java enums without a compile error. Checks string literals in ui-hono's src/ and browser/.
	 */
	@Test
	void front_server_names_no_page_or_route() {
		Set<String> names = new java.util.HashSet<>();
		for (UiPage page : UiPage.values()) {
			names.add(page.path());
			names.add(page.name());
		}
		for (UiRouteName route : UiRouteName.values()) {
			names.add(route.name());
			names.add("/uiroute/" + route.name());
		}
		List<String> problems = new ArrayList<>();
		front.forEach((file, text) -> STRING_LITERAL.matcher(text).results()
			.map(match -> Stream.of(match.group(1), match.group(2), match.group(3)).filter(g -> g != null).findFirst().orElse(""))
			.filter(names::contains)
			.forEach(literal -> problems.add("\"" + literal + "\" in " + ROOT.relativize(file))));
		assertTrue(problems.isEmpty(), "Page URLs or route names written in ui-hono; take them from the Page table"
			+ " (src/pages.ts) or the route table, which come from UiPage and UiRouteName: " + problems);
	}

	/**
	 * The Front server renders HTML on the server, so an unescaped View model value is an injection there, not only in
	 * one browser. raw() is allowed in the templates' attrs.ts, which escapes what it joins, and in shell.ts for the
	 * fragment the Front server rendered and its own dev reload script.
	 */
	@Test
	void no_raw_html_from_view_model_data() {
		List<String> problems = new ArrayList<>();
		Map<Path, String> all = new HashMap<>(templates);
		all.putAll(front);
		all.forEach((file, text) -> RAW_CALL.matcher(text).results().forEach(match -> {
			if (file.equals(ATTRS)) return;
			if (file.equals(SHELL) && SHELL_RAW_ARGUMENTS.contains(match.group(1))) return;
			problems.add(match.group() + " in " + ROOT.relativize(file));
		}));
		assertTrue(problems.isEmpty(), "raw() on data that may come from a view model; let html`...` escape it: "
			+ problems);
	}

	/**
	 * A component's {@code /uiroute/} URL is no page: pushed into the address bar, a reload or a link opened in a new tab
	 * would show a bare fragment. Only Page URLs are pushed; a component swap leaves the history alone.
	 */
	@Test
	void component_urls_are_never_pushed() {
		List<String> problems = new ArrayList<>();
		Map<Path, String> all = new HashMap<>(templates);
		all.putAll(front);
		all.forEach((file, text) -> TAG.matcher(text).results().map(match -> match.group()).forEach(tag -> {
			Matcher push = PUSH_URL_ATTRIBUTE.matcher(tag);
			if (!push.find() || push.group(1).strip().equals("false")) return;
			Matcher get = GET_ATTRIBUTE.matcher(tag);
			boolean componentUrl = get.find() && (ROUTE_URL.matcher(get.group(1)).matches() || get.group(1).contains("/uiroute/"));
			if (componentUrl || push.group(1).contains("/uiroute/") || ROUTE_URL.matcher(push.group(1)).matches()) {
				problems.add(tag + " in " + ROOT.relativize(file));
			}
		}));
		assertTrue(problems.isEmpty(), "elements that push a /uiroute/ URL into the history; push a Page URL from the"
			+ " Page table, or drop hx-push-url: " + problems);
	}

	/** A view model type written by hand in TypeScript drifts from its Java record without a compile error. */
	@Test
	void view_model_types_come_from_java() {
		List<String> problems = new ArrayList<>();
		Map<Path, String> all = new HashMap<>(templates);
		all.putAll(front);
		all.forEach((file, text) -> VM_TYPE.matcher(text).results()
			.forEach(match -> problems.add(match.group(1) + " in " + ROOT.relativize(file))));
		assertTrue(problems.isEmpty(), "hand-written view model types; write a Java record named *VM instead and import"
			+ " the type typescript-generator writes into generated/types/vm-types.d.ts: " + problems);
	}

	/** A mutation URL from an API client breaks tsc when the Java method or path changes; a literal URL does not. */
	@Test
	void mutation_urls_come_from_the_api_clients() {
		List<String> problems = new ArrayList<>();
		templates.forEach((file, text) -> MUTATION_ATTRIBUTE.matcher(text).results()
			.filter(match -> !API_CALL.matcher(match.group(2)).matches())
			.forEach(match -> problems.add(match.group() + " in " + ROOT.relativize(file))));
		assertTrue(problems.isEmpty(), "mutation attributes with a literal URL; use a call on an API client from"
			+ " app/api.ts, like hx-post=\"${reservationApi.accept()}\": " + problems);
	}

	/**
	 * The API clients build only the URL, so the verb comes from the attribute: it must be the HTTP method of the
	 * {@code *ActionReceiver} method the URL comes from, or the request ends in a 405.
	 */
	@Test
	void mutation_verbs_match_the_java_methods() {
		Map<String, String> receiverOfClient = new HashMap<>();
		API_CLIENT.matcher(read(HTMLRENDER.resolve("app/api.ts"))).results()
			.forEach(match -> receiverOfClient.put(match.group(1), match.group(2)));
		List<String> problems = new ArrayList<>();
		templates.forEach((file, text) -> MUTATION_ATTRIBUTE.matcher(text).results().forEach(match -> {
			Matcher call = API_CALL.matcher(match.group(2));
			if (!call.matches() || !receiverOfClient.containsKey(call.group(1))) return;
			String receiver = receiverOfClient.get(call.group(1));
			String verb = match.group(1).toUpperCase();
			importedClasses.stream().filter(javaClass -> javaClass.getSimpleName().equals(receiver))
				.flatMap(javaClass -> javaClass.getMethods().stream())
				.filter(method -> method.getName().equals(call.group(2)))
				.forEach(method -> httpMethod(method).filter(http -> !http.equals(verb)).ifPresent(http ->
					problems.add(match.group() + " in " + ROOT.relativize(file) + ", but " + method.getFullName() + " is @" + http)));
		}));
		assertTrue(problems.isEmpty(), "mutation attributes whose verb differs from the Java method: " + problems);
	}

	/** The browser reads the status and headers: 204 with HX-Trigger on success, 400 problem details on invalid input. */
	@Test
	void action_receivers_answer_with_a_response() {
		List<String> problems = importedClasses.stream()
			.filter(javaClass -> javaClass.getSimpleName().endsWith("ActionReceiver"))
			.flatMap(javaClass -> javaClass.getMethods().stream())
			.filter(method -> httpMethod(method).isPresent())
			.filter(method -> !method.getRawReturnType().getName().equals(RESPONSE))
			.map(method -> method.getFullName() + " returns " + method.getRawReturnType().getName())
			.toList();
		assertTrue(problems.isEmpty(), "*ActionReceiver methods that do not return a jakarta.ws.rs.core.Response (204 +"
			+ " HX-Trigger on success, 400 problem details from ProblemResponse on invalid input): " + problems);
	}

	/** Route URLs and event names through the helpers of app/api.ts break tsc when the Java enums change. */
	@Test
	void route_urls_and_event_names_come_from_the_helpers() {
		List<String> events = importedClasses.stream()
			.filter(javaClass -> javaClass.getName().equals(PKG_ROOT + ".cross.htmlrender.app.UiEventName"))
			.flatMap(javaClass -> javaClass.getEnumConstants().stream())
			.map(constant -> constant.name())
			.toList();
		List<String> problems = new ArrayList<>();
		templates.forEach((file, text) -> {
			GET_ATTRIBUTE.matcher(text).results()
				.filter(match -> !ROUTE_URL.matcher(match.group(1)).matches())
				.forEach(match -> problems.add(match.group() + " in " + ROOT.relativize(file) + " (use nameUrl/nameIdUrl)"));
			TRIGGER_ATTRIBUTE.matcher(text).results()
				.filter(match -> Stream.of(match.group(1).replaceAll("\\$\\{[^}]*\\}", " ").split("[^\\w]+"))
					.anyMatch(events::contains))
				.forEach(match -> problems.add(match.group() + " in " + ROOT.relativize(file) + " (use eventName)"));
		});
		assertTrue(problems.isEmpty(), "literal route URLs or event names in templates; take them from app/api.ts: "
			+ problems);
	}

	/** A template stringified early escapes twice when render() or the shell stringifies it again. */
	@Test
	void only_render_and_the_shell_stringify_templates() {
		Path render = HTMLRENDER.resolve("infra/render.ts");
		List<String> problems = new ArrayList<>();
		Map<Path, String> all = new HashMap<>(templates);
		all.putAll(front);
		all.forEach((file, text) -> {
			if (!file.equals(render) && !file.equals(SHELL) && STRINGIFIED_TEMPLATE.matcher(text).find()) {
				problems.add(ROOT.relativize(file).toString());
			}
		});
		assertTrue(problems.isEmpty(), "String(...) on a template result outside infra/render.ts and ui-hono's"
			+ " src/shell.ts; return the template and let render() stringify it: " + problems);
	}

	/**
	 * A 4xx or 5xx is neither swapped nor pushed: the error rules show the banner (or, for a 401, load the page), and a
	 * form's problem details go to form-problems.
	 */
	@Test
	void errors_are_not_swapped_and_show_the_error_banner() {
		Path rules = UI.resolve("browser/error-rules.ts");
		String code = withoutComments(read(rules));
		List<String> problems = new ArrayList<>();
		if (!Pattern.compile("noSwap\\s*=[^;]*[\"']4xx[\"'][^;]*[\"']5xx[\"']").matcher(code).find()) {
			problems.add(ROOT.relativize(rules) + " no longer adds \"4xx\" and \"5xx\" to htmx.config.noSwap");
		}
		if (!Pattern.compile("\\.push\\s*=\\s*[\"']false[\"']").matcher(code).find()) {
			problems.add(ROOT.relativize(rules) + " no longer clears the push of a failed request");
		}
		if (!Pattern.compile("\\bid\\s*=\\s*\"error-banner\"").matcher(read(SHELL)).find()) {
			problems.add(ROOT.relativize(SHELL) + " has no element with id=\"error-banner\"");
		}
		String main = withoutComments(read(UI.resolve("browser/main.ts")));
		if (!main.contains("registerErrorRules(")) problems.add("ui-hono/browser/main.ts no longer registers the error rules");
		assertTrue(problems.isEmpty(), "errors would be swapped into the page, pushed, or not shown: " + problems);
	}

	/**
	 * A form's problem details are shown on its fields by the form-problems extension, not swapped: the form keeps what
	 * was typed. So a form swaps nothing ({@code hx-swap="none"}), has a {@code [data-form-problems]} element for the
	 * text that belongs to no field, and has no {@code hx-status}.
	 */
	@Test
	void forms_leave_problem_details_to_the_form_problems_extension() {
		List<String> problems = new ArrayList<>();
		templates.forEach((file, text) -> FORM_TAG.matcher(text).results().forEach(match -> {
			String tag = match.group();
			String where = " in " + ROOT.relativize(file);
			if (tag.contains("hx-status")) problems.add(tag + where + " has hx-status");
			if (!NO_SWAP.matcher(tag).find()) problems.add(tag + where + " lacks hx-swap=\"none\"");
			if (!text.contains("data-form-problems")) problems.add(tag + where + ": the file has no [data-form-problems]");
		}));
		String main = withoutComments(read(UI.resolve("browser/main.ts")));
		if (!main.contains("registerFormProblemsExtension(")) problems.add("ui-hono/browser/main.ts no longer registers form-problems");
		assertTrue(problems.isEmpty(), "forms whose problem details would be swapped or not shown: " + problems);
	}

	/** Bulma is vendored under the versioned asset path like htmx: no CDN at runtime. Another CSS framework is fine. */
	@Test
	void bulma_is_vendored() {
		List<String> problems = new ArrayList<>();
		STYLESHEET_HREF.matcher(read(SHELL)).results().map(match -> match.group(1))
			.filter(href -> href.toLowerCase().contains("bulma"))
			.forEach(href -> {
				Matcher vendored = VENDORED_BULMA.matcher(href);
				if (!vendored.matches()) {
					problems.add(href + " is not the vendored ${assets}/css/bulma/<version>/bulma.min.css");
				} else if (!Files.isRegularFile(UI.resolve("static").resolve(vendored.group(1)))) {
					problems.add(href + " is not in " + ROOT.relativize(UI.resolve("static")));
				}
			});
		assertTrue(problems.isEmpty(), ROOT.relativize(SHELL) + " loads Bulma from elsewhere: " + problems);
	}

	/** The extensions register at parse time, so htmx must be there first and neither may wait for the page. */
	@Test
	void htmx_loads_before_the_bundle_and_neither_waits() {
		List<String> scripts = SCRIPT.matcher(read(SHELL)).results().map(match -> match.group(1)).toList();
		int htmx = indexOf(scripts, "/js/htmx/");
		int bundle = indexOf(scripts, "/js/front.js");
		List<String> problems = new ArrayList<>();
		if (htmx < 0) problems.add("no <script> for ${assets}/js/htmx/<version>/htmx.js");
		if (bundle < 0) problems.add("no <script> for ${assets}/js/front.js");
		if (htmx >= 0 && bundle >= 0 && bundle < htmx) problems.add("the bundle loads before htmx");
		for (int i : new int[] {htmx, bundle}) {
			if (i >= 0 && Pattern.compile("\\b(defer|async)\\b|type\\s*=\\s*\"module\"").matcher(scripts.get(i)).find()) {
				problems.add("<script" + scripts.get(i) + "> is deferred, async or a module");
			}
		}
		assertTrue(problems.isEmpty(), ROOT.relativize(SHELL) + ": load htmx, then the bundle, both plain <script src>:"
			+ " " + problems);
	}

	/** The Front server serves the shell and the assets: a copy in Quarkus would be served to nobody, and drift. */
	@Test
	void quarkus_serves_no_page_or_asset() {
		List<String> problems = Stream.of("app-server", "inbound-http-json-vm")
			.map(module -> ROOT.resolve(module).resolve("src/main/resources/META-INF/resources"))
			.flatMap(web -> Stream.of("index.html", "js/htmx", "js/hono", "css/bulma").map(web::resolve))
			.filter(Files::exists)
			.map(path -> ROOT.relativize(path).toString())
			.toList();
		assertTrue(problems.isEmpty(), "Quarkus serves pages or assets the Front server (ui-hono) owns; delete them: "
			+ problems);
	}

	/** Behind the Front server, Quarkus must take the client's host, scheme and address from X-Forwarded-*. */
	@Test
	void quarkus_trusts_the_front_server_as_proxy() {
		Path properties = ROOT.resolve("app-server/src/main/resources/application.properties");
		List<String> lines = read(properties).lines().map(String::strip).toList();
		List<String> problems = Stream.of("quarkus.http.proxy.proxy-address-forwarding=true",
				"quarkus.http.proxy.enable-forwarded-host=true")
			.filter(setting -> !lines.contains(setting))
			.toList();
		if (lines.stream().noneMatch(line -> line.startsWith("quarkus.http.proxy.trusted-proxies="))) {
			problems = new ArrayList<>(problems);
			problems.add("quarkus.http.proxy.trusted-proxies=<the Front server's address>");
		}
		assertTrue(problems.isEmpty(), ROOT.relativize(properties) + " lacks the proxy settings: " + problems);
	}

	/** Only tsc --noEmit turns a renamed view model field, page or route into a build failure, in both modules. */
	@Test
	void typecheck_runs_in_verify() {
		for (Path module : List.of(MODULE, UI)) {
			Path pom = module.resolve("pom.xml");
			List<String> typecheck = EXECUTION.matcher(read(pom).replaceAll("(?s)<!--.*?-->", "")).results()
				.map(match -> match.group(1))
				.filter(execution -> execution.contains("<arguments>run typecheck</arguments>"))
				.toList();
			assertTrue(!typecheck.isEmpty(), ROOT.relativize(pom) + " has no execution running `npm run typecheck`;"
				+ " restore the typecheck execution of frontend-maven-plugin");
			for (String execution : typecheck) {
				Matcher phase = PHASE.matcher(execution);
				assertTrue(!phase.find() || PHASES_UP_TO_VERIFY.contains(phase.group(1)), ROOT.relativize(pom)
					+ " binds typecheck to phase " + phase.group(1) + ", after verify");
			}
			assertTrue(Pattern.compile("\"typecheck\"\\s*:\\s*\"tsc --noEmit\"").matcher(read(module.resolve("package.json"))).find(),
				ROOT.relativize(module.resolve("package.json")) + " lost its script \"typecheck\": \"tsc --noEmit\"; restore it");
		}
	}

	/** Generated types, the Node installs, npm packages and the Front server's build are rebuilt by every ./mvnw verify. */
	@Test
	void generated_and_node_dirs_are_git_ignored() {
		List<String> lines = read(ROOT.resolve(".gitignore")).lines().map(String::strip)
			.filter(line -> !line.startsWith("#")).toList();
		List<String> problems = new ArrayList<>();
		if (lines.stream().noneMatch(line -> line.contains("htmlrender/generated"))) problems.add("**/cross/htmlrender/generated/");
		if (lines.stream().noneMatch(line -> line.endsWith("inbound-http-json-vm/node/"))) problems.add("/inbound-http-json-vm/node/");
		if (lines.stream().noneMatch(line -> line.endsWith("ui-hono/node/"))) problems.add("/ui-hono/node/");
		if (lines.stream().noneMatch(line -> line.endsWith("ui-hono/dist/"))) problems.add("/ui-hono/dist/");
		if (lines.stream().noneMatch(line -> line.startsWith("node_modules") || line.contains("/node_modules"))) problems.add("node_modules/");
		assertTrue(problems.isEmpty(), ".gitignore does not ignore build output; add: " + problems);
	}

	@Test
	void hono_in_front_guides_stay_linked_from_the_architecture_section() {
		Matcher section = Pattern.compile("(?ms)^## Architecture$(.*?)(?=^## |\\z)").matcher(read(ROOT.resolve("README.md")));
		assertTrue(section.find() && section.group(1).contains("/docs/techniques/hono-in-front/README.md)")
				&& section.group(1).contains("/docs/technologies/hono-quarkus/README.md)"),
			"README.md's ## Architecture section no longer links the Hono in front Technique and its Hono + Quarkus"
				+ " page; restore the links");
	}

	private static Map<Path, String> typeScriptIn(Path dir) throws IOException {
		Map<Path, String> files = new HashMap<>();
		try (Stream<Path> paths = Files.walk(dir)) {
			for (Path file : paths.filter(f -> f.toString().endsWith(".ts")).toList()) {
				if (!dir.relativize(file).toString().replace('\\', '/').contains("generated/")) {
					files.put(file, withoutComments(Files.readString(file)));
				}
			}
		}
		return files;
	}

	private static Optional<String> httpMethod(JavaMethod method) {
		return method.getAnnotations().stream()
			.map(annotation -> annotation.getRawType().getName())
			.filter(name -> name.startsWith("jakarta.ws.rs.") && HTTP_METHODS.contains(name.substring("jakarta.ws.rs.".length())))
			.map(name -> name.substring("jakarta.ws.rs.".length()))
			.findFirst();
	}

	private static int indexOf(List<String> scripts, String src) {
		for (int i = 0; i < scripts.size(); i++) {
			if (scripts.get(i).contains(src)) return i;
		}
		return -1;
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
