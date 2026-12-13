package org.acme.shop.devsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.ArchConfiguration;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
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
 * Checks the conventions of the htmx + Hono frontend in {@code inbound-http-json-vm} that the TypeScript compiler
 * cannot: every URL, event name and view model type in a template comes from the Java side, the action receivers
 * answer as the extension expects, and {@code index.html}, the module pom, {@code .gitignore} and the README keep
 * what the frontend relies on. The architecture is explained in the htmx + Hono link of the README.
 * <p>
 * The TypeScript and HTML checks read the sources as text: an {@code hx-*} attribute is found in a template string,
 * not in markup built some other way. The class scan is set up as in {@code ArchitectureTest}: project JARs
 * included, third-party classes only by name.
 * <p>
 * Runs with app-server as the working directory, as surefire and IDEs do for a Maven module.
 */
class HtmxHonoConventionsTest {
	private static final String PKG_ROOT = "org.acme.shop";
	private static final String PKG_ROOT_PATH = "/" + PKG_ROOT.replace('.', '/') + "/";

	/** The project root: the parent of app-server. */
	private static final Path ROOT = Path.of("").toAbsolutePath().getParent();
	private static final Path MODULE = ROOT.resolve("inbound-http-json-vm");
	private static final Path SOURCES = MODULE.resolve("src/main/java");
	private static final Path HTMLRENDER = SOURCES.resolve(PKG_ROOT.replace('.', '/') + "/cross/htmlrender");
	private static final Path WEB_RESOURCES = MODULE.resolve("src/main/resources/META-INF/resources");

	/** An attribute value in a template: {@code ${...}} expressions (which may hold quotes) and plain text. */
	private static final String VALUE = "\"((?:\\$\\{[^}]*\\}|\\$(?!\\{)|[^\"$])*)\"";
	private static final Pattern MUTATION_ATTRIBUTE = Pattern.compile("hx-(post|put|patch|delete)\\s*=\\s*" + VALUE);
	private static final Pattern GET_ATTRIBUTE = Pattern.compile("hx-get\\s*=\\s*" + VALUE);
	private static final Pattern TRIGGER_ATTRIBUTE = Pattern.compile("hx-trigger\\s*=\\s*" + VALUE);
	private static final Pattern API_CALL = Pattern.compile("\\s*\\$\\{\\s*(\\w+Api)\\.(\\w+)\\([^}]*\\)\\s*\\}\\s*");
	private static final Pattern ROUTE_URL = Pattern.compile("\\s*\\$\\{\\s*(nameUrl|nameIdUrl)\\([^}]*\\)\\s*\\}\\s*");
	private static final Pattern API_CLIENT = Pattern.compile("export\\s+const\\s+(\\w+)\\s*=\\s*new\\s+(\\w+)Client\\s*\\(");
	private static final Pattern VM_TYPE = Pattern.compile(
		"(?m)^\\s*(?:export\\s+)?(?:declare\\s+)?(?:type|interface)\\s+(\\w*VM)\\b");
	/** {@code String(} on a template result: a Hono {@code html`...`} or a component call like {@code Page(vm)}. */
	private static final Pattern STRINGIFIED_TEMPLATE = Pattern.compile("\\bString\\(\\s*(?:html\\s*`|[A-Z]\\w*\\s*\\()");
	/** A form's start tag in a template; {@code ${...}} expressions may hold a {@code >}. */
	private static final Pattern FORM_TAG = Pattern.compile("<form\\b(?:\\$\\{[^}]*\\}|[^>])*>");
	private static final Pattern NO_SWAP = Pattern.compile("hx-swap\\s*=\\s*\"none\"");
	private static final Pattern SCRIPT = Pattern.compile("<script\\b([^>]*)>");
	private static final Pattern STYLESHEET_HREF = Pattern.compile("<link\\b[^>]*\\bhref\\s*=\\s*\"([^\"]*)\"[^>]*>");
	private static final Pattern VENDORED_BULMA = Pattern.compile("/css/bulma/[^/]+/bulma(\\.min)?\\.css");
	private static final Pattern EXECUTION = Pattern.compile("(?s)<execution>(.*?)</execution>");
	private static final Pattern PHASE = Pattern.compile("<phase>\\s*([\\w-]+)\\s*</phase>");

	private static final Set<String> HTTP_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");
	private static final String RESPONSE = "jakarta.ws.rs.core.Response";
	private static final String IF_BUILD_PROFILE = "io.quarkus.arc.profile.IfBuildProfile";
	/** The Maven default lifecycle up to verify: typecheck bound to a later phase does not run in ./mvnw verify. */
	private static final List<String> PHASES_UP_TO_VERIFY = List.of("validate", "initialize", "generate-sources",
		"process-sources", "generate-resources", "process-resources", "compile", "process-classes",
		"generate-test-sources", "process-test-sources", "generate-test-resources", "process-test-resources",
		"test-compile", "process-test-classes", "test", "prepare-package", "package", "pre-integration-test",
		"integration-test", "post-integration-test", "verify");

	private static final ImportOption EXCLUDE_THIRD_PARTY_JARS =
		location -> !location.isJar() || location.contains(PKG_ROOT_PATH);

	static JavaClasses importedClasses;
	/** Every hand-written TypeScript file of the module (generated/ excluded), without comments. */
	static Map<Path, String> typeScript;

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
		typeScript = new HashMap<>();
		try (Stream<Path> files = Files.walk(SOURCES)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".ts")).toList()) {
				if (!SOURCES.relativize(file).toString().replace('\\', '/').contains("/generated/")) {
					typeScript.put(file, withoutComments(Files.readString(file)));
				}
			}
		}
	}

	/** Checks the route keys against the Java UiRouteName enum: without it a missing route shows only at runtime. */
	@Test
	void routes_are_checked_against_the_route_names() {
		Path routes = HTMLRENDER.resolve("app/routes.ts");
		assertTrue(Pattern.compile("\\bsatisfies\\s+Record<\\s*UiRouteName\\s*,\\s*RouteDefinition\\s*>")
				.matcher(withoutComments(read(routes))).find(),
			ROOT.relativize(routes) + " lost `satisfies Record<UiRouteName, RouteDefinition>` after `routes`; restore it,"
				+ " so a missing or misspelled route breaks tsc --noEmit");
	}

	/** A view model type written by hand in TypeScript drifts from its Java record without a compile error. */
	@Test
	void view_model_types_come_from_java() {
		List<String> problems = new ArrayList<>();
		typeScript.forEach((file, text) -> VM_TYPE.matcher(text).results()
			.forEach(match -> problems.add(match.group(1) + " in " + ROOT.relativize(file))));
		assertTrue(problems.isEmpty(), "hand-written view model types; write a Java record named *VM instead and import"
			+ " the type typescript-generator writes into generated/types/vm-types.d.ts: " + problems);
	}

	/** A mutation URL from an API client breaks tsc when the Java method or path changes; a literal URL does not. */
	@Test
	void mutation_urls_come_from_the_api_clients() {
		List<String> problems = new ArrayList<>();
		typeScript.forEach((file, text) -> MUTATION_ATTRIBUTE.matcher(text).results()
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
		typeScript.forEach((file, text) -> MUTATION_ATTRIBUTE.matcher(text).results().forEach(match -> {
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

	/** The extensions read the status and headers: 204 with HX-Trigger on success, 400 problem details on invalid input. */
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
		typeScript.forEach((file, text) -> {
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

	/** A template stringified early renders differently from one the extension renders, and escapes twice. */
	@Test
	void only_render_stringifies_templates() {
		Path render = HTMLRENDER.resolve("infra/render.ts");
		List<String> problems = new ArrayList<>();
		typeScript.forEach((file, text) -> {
			if (!file.equals(render) && STRINGIFIED_TEMPLATE.matcher(text).find()) problems.add(ROOT.relativize(file).toString());
		});
		assertTrue(problems.isEmpty(), "String(...) on a template result outside infra/render.ts; return the template"
			+ " and let the extension render it: " + problems);
	}

	/** htmx asks for HTML, but the envelopes are JSON: without the Accept header the receivers answer 406. */
	@Test
	void extension_asks_for_json() {
		Path extension = HTMLRENDER.resolve("infra/hx-hono.ts");
		assertTrue(Pattern.compile("(?s)htmx_config_request\\s*:.*?headers\\[\\s*[\"']Accept[\"']\\s*\\]\\s*=")
				.matcher(withoutComments(read(extension))).find(),
			ROOT.relativize(extension) + " no longer sets the Accept header in htmx_config_request; restore it, the"
				+ " envelopes are JSON");
	}

	/**
	 * A 5xx body is an error page, and problem details are JSON: swapped into a component either replaces the UI; the
	 * banner shows them instead. For problem details this checks only that the extension names the media type and
	 * stops a swap; that the two belong together is for review.
	 */
	@Test
	void server_errors_show_the_error_banner() {
		Path extension = HTMLRENDER.resolve("infra/hx-hono.ts");
		Path index = WEB_RESOURCES.resolve("index.html");
		List<String> problems = new ArrayList<>();
		String code = withoutComments(read(extension));
		if (!Pattern.compile("noSwap\\s*=[^;]*[\"']5xx[\"']").matcher(code).find()) {
			problems.add(ROOT.relativize(extension) + " no longer adds \"5xx\" to htmx.config.noSwap");
		}
		if (!code.contains("\"application/problem+json\"") || !Pattern.compile("\\.swap\\s*=\\s*[\"']none[\"']").matcher(code).find()) {
			problems.add(ROOT.relativize(extension) + " no longer stops the swap of an application/problem+json response");
		}
		if (!Pattern.compile("\\bid\\s*=\\s*\"error-banner\"").matcher(read(index)).find()) {
			problems.add(ROOT.relativize(index) + " has no element with id=\"error-banner\"");
		}
		assertTrue(problems.isEmpty(), "server errors would be swapped into the page or not shown: " + problems);
	}

	/**
	 * A form's problem details are shown on its fields by the form-problems extension, not swapped: the form keeps what
	 * was typed. So a form swaps nothing ({@code hx-swap="none"}), has a {@code [data-form-problems]} element for the
	 * text that belongs to no field, and has no {@code hx-status}, which would override the extension's
	 * {@code ctx.swap = "none"} and swap the JSON into the page.
	 */
	@Test
	void forms_leave_problem_details_to_the_form_problems_extension() {
		List<String> problems = new ArrayList<>();
		typeScript.forEach((file, text) -> FORM_TAG.matcher(text).results().forEach(match -> {
			String tag = match.group();
			String where = " in " + ROOT.relativize(file);
			if (tag.contains("hx-status")) problems.add(tag + where + " has hx-status");
			if (!NO_SWAP.matcher(tag).find()) problems.add(tag + where + " lacks hx-swap=\"none\"");
			if (!text.contains("data-form-problems")) problems.add(tag + where + ": the file has no [data-form-problems]");
		}));
		String main = withoutComments(read(HTMLRENDER.resolve("app/main.ts")));
		if (!main.contains("registerFormProblemsExtension(")) problems.add("app/main.ts no longer registers form-problems");
		assertTrue(problems.isEmpty(), "forms whose problem details would be swapped or not shown: " + problems);
	}

	/** Bulma is vendored at a versioned path like htmx: no CDN at runtime. Another CSS framework is fine. */
	@Test
	void bulma_is_vendored() {
		Path index = WEB_RESOURCES.resolve("index.html");
		List<String> problems = new ArrayList<>();
		STYLESHEET_HREF.matcher(read(index)).results().map(match -> match.group(1))
			.filter(href -> href.toLowerCase().contains("bulma"))
			.forEach(href -> {
				if (!VENDORED_BULMA.matcher(href).matches()) {
					problems.add(href + " is not the vendored /css/bulma/<version>/bulma.min.css");
				} else if (!Files.isRegularFile(WEB_RESOURCES.resolve(href.substring(1)))) {
					problems.add(href + " is not in " + ROOT.relativize(WEB_RESOURCES));
				}
			});
		assertTrue(problems.isEmpty(), ROOT.relativize(index) + " loads Bulma from elsewhere: " + problems);
	}

	/** The extension registers at parse time, so htmx must be there first and neither may wait for the page. */
	@Test
	void htmx_loads_before_the_bundle_and_neither_waits() {
		Path index = WEB_RESOURCES.resolve("index.html");
		List<String> scripts = SCRIPT.matcher(read(index)).results().map(match -> match.group(1)).toList();
		int htmx = indexOf(scripts, "/js/htmx/");
		int bundle = indexOf(scripts, "/js/hono/hx-hono.js");
		List<String> problems = new ArrayList<>();
		if (htmx < 0) problems.add("no <script> for /js/htmx/<version>/htmx.js");
		if (bundle < 0) problems.add("no <script> for /js/hono/hx-hono.js");
		if (htmx >= 0 && bundle >= 0 && bundle < htmx) problems.add("the bundle loads before htmx");
		for (int i : new int[] {htmx, bundle}) {
			if (i >= 0 && Pattern.compile("\\b(defer|async)\\b|type\\s*=\\s*\"module\"").matcher(scripts.get(i)).find()) {
				problems.add("<script" + scripts.get(i) + "> is deferred, async or a module");
			}
		}
		assertTrue(problems.isEmpty(), ROOT.relativize(index) + ": load htmx, then the bundle, both plain <script src>:"
			+ " " + problems);
	}

	/** Dev reload watches files and keeps connections open: it must not exist in a test or production build. */
	@Test
	void dev_reload_beans_are_dev_only() {
		List<String> problems = importedClasses.stream()
			.filter(javaClass -> javaClass.getPackageName().equals(PKG_ROOT + ".cross.devreload"))
			.filter(javaClass -> javaClass.isTopLevelClass())
			.filter(javaClass -> !javaClass.getAnnotations().stream().anyMatch(HtmxHonoConventionsTest::isDevOnly))
			.map(JavaClass::getName)
			.toList();
		assertTrue(problems.isEmpty(), "cross.devreload classes without @IfBuildProfile(\"dev\"): " + problems);
	}

	/** Only tsc --noEmit turns a renamed view model field, route or event into a build failure. */
	@Test
	void typecheck_runs_in_verify() {
		Path pom = MODULE.resolve("pom.xml");
		List<String> typecheck = EXECUTION.matcher(read(pom).replaceAll("(?s)<!--.*?-->", "")).results()
			.map(match -> match.group(1))
			.filter(execution -> execution.contains("<arguments>run typecheck</arguments>"))
			.toList();
		assertTrue(!typecheck.isEmpty(), ROOT.relativize(pom) + " has no execution running `npm run typecheck`; restore"
			+ " the typecheck execution of frontend-maven-plugin");
		for (String execution : typecheck) {
			Matcher phase = PHASE.matcher(execution);
			assertTrue(!phase.find() || PHASES_UP_TO_VERIFY.contains(phase.group(1)), ROOT.relativize(pom)
				+ " binds typecheck to phase " + phase.group(1) + ", after verify; bind it to process-classes");
		}
		assertTrue(Pattern.compile("\"typecheck\"\\s*:\\s*\"tsc --noEmit\"").matcher(read(MODULE.resolve("package.json"))).find(),
			"inbound-http-json-vm/package.json lost its script \"typecheck\": \"tsc --noEmit\"; restore it");
	}

	/** Generated types, the Node install and npm packages are build output, rebuilt by every ./mvnw verify. */
	@Test
	void generated_and_node_dirs_are_git_ignored() {
		List<String> lines = read(ROOT.resolve(".gitignore")).lines().map(String::strip)
			.filter(line -> !line.startsWith("#")).toList();
		List<String> problems = new ArrayList<>();
		if (lines.stream().noneMatch(line -> line.contains("htmlrender/generated"))) problems.add("**/cross/htmlrender/generated/");
		if (lines.stream().noneMatch(line -> line.endsWith("inbound-http-json-vm/node/"))) problems.add("/inbound-http-json-vm/node/");
		if (lines.stream().noneMatch(line -> line.startsWith("node_modules") || line.contains("/node_modules"))) problems.add("node_modules/");
		assertTrue(problems.isEmpty(), ".gitignore does not ignore build output of inbound-http-json-vm; add: " + problems);
	}

	@Test
	void htmx_hono_guide_stays_linked_from_the_architecture_section() {
		Matcher section = Pattern.compile("(?ms)^## Architecture$(.*?)(?=^## |\\z)").matcher(read(ROOT.resolve("README.md")));
		assertTrue(section.find() && section.group(1).contains("/docs/techniques/htmx-hono/README.md)"),
			"README.md's ## Architecture section no longer links the htmx + Hono frontend guide; restore the link");
	}

	private static Optional<String> httpMethod(JavaMethod method) {
		return method.getAnnotations().stream()
			.map(annotation -> annotation.getRawType().getName())
			.filter(name -> name.startsWith("jakarta.ws.rs.") && HTTP_METHODS.contains(name.substring("jakarta.ws.rs.".length())))
			.map(name -> name.substring("jakarta.ws.rs.".length()))
			.findFirst();
	}

	private static boolean isDevOnly(JavaAnnotation<?> annotation) {
		return annotation.getRawType().getName().equals(IF_BUILD_PROFILE)
			&& "dev".equals(annotation.get("value").orElse(null));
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
