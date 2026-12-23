package org.acme.shop.devsupport;

// Provenance: svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech@b2f8493 app-server/.../devsupport/ArchitectureTest.java (triptych rules only); owned by this project from here on.

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.acme.shop.devsupport.TriptychArchitecture.triptychArchitecture;

import com.tngtech.archunit.ArchConfiguration;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks this project's "Triptych" architecture (see {@link TriptychArchitecture}). The Maven module graph
 * already enforces the hexagonal layering (core depends on no adapter module, adapters not on each other), but
 * it cannot see across features inside the shared core module, nor stop an inbound adapter from injecting an SPI.
 * Those two concerns are checked here, the Library module rules (a {@code lib-<technology>} module, which this
 * project adds for its own shared code, holds only {@code cross} code, no Triptych role, and uses no Technology
 * module; until there is one these rules check nothing), the
 * thread rules: every blocking entry point runs on a virtual thread, nothing on a platform worker thread, and
 * the error rules: every error of {@code inbound-http-jsonapi} and of
 * {@code inbound-http-json-vm} is problem details from {@code ProblemResponse} ({@code tta-http}),
 * every receiver of the JSON API that reads a body answers an unreadable one, and every record of an HTTP module
 * is registered for reflection, so a native image serializes it.
 * <p>
 * Every module reaches app-server as a JAR dependency, so the scan must include project JARs: the predefined
 * DO_NOT_INCLUDE_JARS option would leave only app-server's own classes and make every rule vacuous. External
 * surrogates ({@code <root>.external}) are no part of the system and stay out of the scan
 * ({@link ExcludeExternalSurrogates}), here and in every other test that imports the root package.
 */
class ArchitectureTest {
	private static final String PKG_ROOT = "org.acme.shop";
	private static final String PKG_ROOT_PATH = "/" + PKG_ROOT.replace('.', '/') + "/";
	private static final Pattern INBOUND_MODULE_PATH = Pattern.compile("/inbound-[^/]+/");
	private static final Pattern TECHNOLOGY_MODULE_PATH = Pattern.compile("/(inbound|outbound)-[^/]+/");
	private static final Pattern LIBRARY_MODULE_PATH = Pattern.compile("/lib-[^/]+/");
	/** The four Triptych roles, by the naming {@link TriptychArchitecture} checks. */
	private static final String TRIPTYCH_ROLE_NAME = ".*(SPI|Handler|Receiver|Service)";
	private static final Pattern JSON_API_MODULE_PATH = Pattern.compile("/inbound-http-jsonapi/");
	private static final Pattern JSON_VM_MODULE_PATH = Pattern.compile("/inbound-http-json-vm/");
	private static final Pattern HTTP_MODULE_PATH = Pattern.compile("/inbound-http-[^/]+/");
	private static final String PROBLEM_RESPONSE = "io.github.svene.tta.http.ProblemResponse";
	private static final String PROBLEM_JSON = "application/problem+json";

	private static final String JAX_RS_PATH = "jakarta.ws.rs.Path";
	private static final String SERVER_EXCEPTION_MAPPER = "org.jboss.resteasy.reactive.server.ServerExceptionMapper";
	private static final String MISMATCHED_INPUT = "com.fasterxml.jackson.databind.exc.MismatchedInputException";
	private static final String WEB_APPLICATION_EXCEPTION = "jakarta.ws.rs.WebApplicationException";
	private static final List<String> BODY_METHODS = List.of("jakarta.ws.rs.POST", "jakarta.ws.rs.PUT", "jakarta.ws.rs.PATCH");

	private static final String REGISTER_FOR_REFLECTION = "io.quarkus.runtime.annotations.RegisterForReflection";
	private static final String RUN_ON_VIRTUAL_THREAD = "io.smallrye.common.annotation.RunOnVirtualThread";
	private static final String BLOCKING = "io.smallrye.common.annotation.Blocking";
	private static final String MESSAGING_BLOCKING = "io.smallrye.reactive.messaging.annotations.Blocking";
	private static final List<String> REST_ANNOTATIONS = List.of(
		"jakarta.ws.rs.GET", "jakarta.ws.rs.POST", "jakarta.ws.rs.PUT", "jakarta.ws.rs.DELETE", "jakarta.ws.rs.PATCH");
	/** What makes a method a Kafka or scheduler entry point; the last two hold a repeated annotation. */
	private static final List<String> MESSAGE_AND_TIMER_ANNOTATIONS = List.of(
		"org.eclipse.microprofile.reactive.messaging.Incoming", "io.quarkus.scheduler.Scheduled",
		"io.smallrye.reactive.messaging.annotations.Incomings", "io.quarkus.scheduler.Scheduled$Schedules");
	private static final List<String> STREAM_TYPES = List.of("io.smallrye.mutiny.Uni", "io.smallrye.mutiny.Multi");

	/** Skips third-party JARs during the scan; project JARs (core, every adapter module) stay included. */
	private static final ImportOption EXCLUDE_THIRD_PARTY_JARS =
		location -> !location.isJar() || location.contains(PKG_ROOT_PATH);

	/**
	 * Packages cannot tell modules apart (all of them share the feature/cross packages), so the module is taken
	 * from the class file's location: {@code .../inbound-x/target/classes/...}, {@code .../inbound-x/target/inbound-x-<v>.jar!/...}
	 * or {@code .../inbound-x/<v>/inbound-x-<v>.jar!/...} in the local repository.
	 */
	private static final DescribedPredicate<JavaClass> RESIDE_IN_INBOUND_MODULE = DescribedPredicate.describe(
		"reside in an inbound-* module",
		javaClass -> javaClass.getSource()
			.map(source -> INBOUND_MODULE_PATH.matcher(source.getUri().toString()).find())
			.orElse(false)
	);

	private static final DescribedPredicate<JavaClass> RESIDE_IN_TECHNOLOGY_MODULE = resideIn("an inbound-* or outbound-* module", TECHNOLOGY_MODULE_PATH);
	private static final DescribedPredicate<JavaClass> RESIDE_IN_LIBRARY_MODULE = resideIn("a lib-* module", LIBRARY_MODULE_PATH);
	private static final DescribedPredicate<JavaClass> RESIDE_IN_HTTP_MODULE = resideIn("an inbound-http-* module", HTTP_MODULE_PATH);
	private static final DescribedPredicate<JavaClass> RESIDE_IN_JSON_API_MODULE = resideIn("inbound-http-jsonapi", JSON_API_MODULE_PATH);
	private static final DescribedPredicate<JavaClass> RESIDE_IN_JSON_VM_MODULE = resideIn("inbound-http-json-vm", JSON_VM_MODULE_PATH);

	/**
	 * A class (not an interface) that has, or implements an interface that has, a {@code @POST}, {@code @PUT} or
	 * {@code @PATCH} method with a parameter that has no JAX-RS annotation: the request body. A Receiver that
	 * implements a generated Contract takes these annotations from it.
	 */
	private static final DescribedPredicate<JavaClass> READ_A_REQUEST_BODY = DescribedPredicate.describe(
		"read a request body",
		javaClass -> !javaClass.isInterface() && Stream.concat(Stream.of(javaClass), javaClass.getAllRawInterfaces().stream())
			.flatMap(type -> type.getMethods().stream())
			.filter(method -> BODY_METHODS.stream().anyMatch(method::isAnnotatedWith))
			.flatMap(method -> method.getParameters().stream())
			.anyMatch(parameter -> parameter.getAnnotations().stream()
				.map(annotation -> annotation.getRawType().getName())
				.noneMatch(name -> name.startsWith("jakarta.ws.rs.") || name.startsWith("org.jboss.resteasy.reactive.")))
	);

	/**
	 * A method that has one of the annotations, or whose declaration in an implemented interface has: a Receiver that
	 * implements a generated Contract takes {@code @GET} and the like from it. A method returning {@code Uni} or
	 * {@code Multi} does not block and stays on the event loop.
	 */
	private static DescribedPredicate<JavaMethod> areBlockingEntryPoints(String kind, List<String> annotations) {
		return DescribedPredicate.describe("are " + kind + " entry points not returning Uni or Multi",
			method -> !method.getOwner().isInterface()
				&& !STREAM_TYPES.contains(method.getRawReturnType().getName())
				&& Stream.concat(Stream.of(method), declarationsInInterfaces(method))
					.anyMatch(declaration -> annotations.stream().anyMatch(declaration::isAnnotatedWith)));
	}

	private static Stream<JavaMethod> declarationsInInterfaces(JavaMethod method) {
		String[] parameterTypes = method.getRawParameterTypes().stream().map(JavaClass::getName).toArray(String[]::new);
		return method.getOwner().getAllRawInterfaces().stream()
			.flatMap(type -> type.tryGetMethod(method.getName(), parameterTypes).stream());
	}

	JavaClasses importedClasses;

	@BeforeEach
	void beforeEach() {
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
	}

	@Test
	void triptych_architecture_is_respected() {
		triptychArchitecture(PKG_ROOT).check(importedClasses);
	}

	/**
	 * Inbound adapters drive the domain through a {@code *Handler} only, never through an outbound port: a
	 * receiver injecting an SPI would compile (SPIs live in core, which every inbound module depends on) and CDI
	 * would hand it the outbound adapter directly, bypassing the use case. Covers every class of an inbound-*
	 * module, not just {@code *Receiver}s, so a helper a receiver delegates to cannot slip through.
	 */
	@Test
	void inbound_adapters_do_not_use_spis() {
		noClasses().that(RESIDE_IN_INBOUND_MODULE)
			.should().dependOnClassesThat().haveSimpleNameEndingWith("SPI")
			.because("inbound adapters must go through a Handler, not bypass it via an outbound port")
			.check(importedClasses);
	}

	/**
	 * Blocking code is written plainly and runs on a virtual thread, which costs next to nothing while it waits:
	 * every entry point that blocks is {@code @RunOnVirtualThread}. On the class it counts for REST only: Quarkus
	 * ignores it there for {@code @Scheduled} methods, and for {@code @Incoming} ones without {@code @Blocking}.
	 */
	@Test
	void entry_points_run_on_virtual_threads() {
		String reason = "a blocking entry point must not hold a platform thread while it waits";
		methods().that(areBlockingEntryPoints("REST", REST_ANNOTATIONS))
			.should().beAnnotatedWith(RUN_ON_VIRTUAL_THREAD)
			.orShould().beDeclaredInClassesThat().areAnnotatedWith(RUN_ON_VIRTUAL_THREAD)
			.because(reason)
			.check(importedClasses);
		methods().that(areBlockingEntryPoints("Kafka or scheduler", MESSAGE_AND_TIMER_ANNOTATIONS))
			.should().beAnnotatedWith(RUN_ON_VIRTUAL_THREAD)
			.because(reason)
			.allowEmptyShould(true)
			.check(importedClasses);
	}

	/** {@code @Blocking} would move a method to the platform worker pool, the limit virtual threads remove. */
	@Test
	void nothing_runs_on_platform_worker_threads() {
		noMethods()
			.should().beAnnotatedWith(MESSAGING_BLOCKING)
			.orShould().beAnnotatedWith(BLOCKING)
			.orShould().beDeclaredInClassesThat().areAnnotatedWith(BLOCKING)
			.because("blocking code runs on virtual threads (@RunOnVirtualThread)")
			.check(importedClasses);
	}

	/**
	 * A Library module ({@code lib-<technology>}) is no part of the triptych: it holds code the Technology modules
	 * of one Technology share, so all of it is cross-cutting and lives under {@code cross}.
	 */
	@Test
	void library_modules_hold_only_cross_code() {
		classes().that(RESIDE_IN_LIBRARY_MODULE)
			.should().resideInAPackage(PKG_ROOT + ".cross..")
			.because("a Library module holds code shared by Technology modules, never a feature")
			.allowEmptyShould(true)
			.check(importedClasses);
	}

	/**
	 * Receivers, SPIs, Handlers and Services belong to core and the Technology modules, never to a Library module.
	 * Seen by name, the convention {@link TriptychArchitecture} uses, and for Receivers also by a class-level
	 * JAX-RS {@code @Path}.
	 */
	@Test
	void library_modules_hold_no_triptych_role() {
		noClasses().that(RESIDE_IN_LIBRARY_MODULE)
			.should().haveNameMatching(TRIPTYCH_ROLE_NAME)
			.orShould().beAnnotatedWith(JAX_RS_PATH)
			.because("a Library module holds shared code only; Receivers, SPIs, Handlers and Services live elsewhere")
			.allowEmptyShould(true)
			.check(importedClasses);
	}

	/**
	 * A Library module may depend on core and on its Technology's framework, never on a Technology module (the
	 * Technology modules depend on it), and it uses no SPI: driving or implementing a port is an adapter's job.
	 */
	@Test
	void library_modules_use_no_technology_module_and_no_spi() {
		noClasses().that(RESIDE_IN_LIBRARY_MODULE)
			.should().dependOnClassesThat(RESIDE_IN_TECHNOLOGY_MODULE)
			.orShould().dependOnClassesThat().haveSimpleNameEndingWith("SPI")
			.because("a Library module serves the Technology modules of one Technology and is no adapter itself")
			.allowEmptyShould(true)
			.check(importedClasses);
	}

	/**
	 * A native image keeps only the reflection data the build registers. Quarkus REST registers the type a resource
	 * method returns, but not the entity of a {@code Response}: Jackson finds no accessors and writes {@code {}}, or
	 * fails on a record it cannot serialize. So every record of an HTTP module, the module's JSON, is registered
	 * itself, nested ones included; a request body record costs nothing extra.
	 */
	@Test
	void http_records_are_registered_for_reflection() {
		classes().that(RESIDE_IN_HTTP_MODULE).and(ARE_RECORDS)
			.should().beAnnotatedWith(REGISTER_FOR_REFLECTION)
			.because("a native image serializes a Response entity only if its type is registered for reflection")
			.check(importedClasses);
	}

	/** By the superclass's name: the import resolves no supertypes, so assignability cannot be asked. */
	private static final DescribedPredicate<JavaClass> ARE_RECORDS = DescribedPredicate.describe(
		"are records",
		javaClass -> javaClass.getRawSuperclass().map(superclass -> superclass.getName().equals("java.lang.Record")).orElse(false)
	);

	private static DescribedPredicate<JavaClass> resideIn(String module, Pattern modulePath) {
		return DescribedPredicate.describe(
			"reside in " + module,
			javaClass -> javaClass.getSource()
				.map(source -> modulePath.matcher(source.getUri().toString()).find())
				.orElse(false)
		);
	}

	/**
	 * The JSON API answers errors with one shape, problem details, and one log line, from {@code ProblemResponse}.
	 * Sees {@code Response.Status.BAD_REQUEST} and {@code CONFLICT}, {@code BadRequestException} and the string
	 * {@code "application/problem+json"}; a literal {@code status(400)} is not seen.
	 */
	@Test
	void json_api_answers_errors_through_problem_response() {
		answerErrorsThroughProblemResponse(RESIDE_IN_JSON_API_MODULE,
			"an error of the JSON API comes from ProblemResponse, which logs the <OP>_… event and answers problem details");
	}

	/**
	 * A failed Action of the view-model module answers the same problem details as the JSON API, from
	 * {@code ProblemResponse}; the browser's form-problems extension shows them on the form's fields. Sees what
	 * {@link #json_api_answers_errors_through_problem_response} sees.
	 */
	@Test
	void json_vm_answers_errors_through_problem_response() {
		answerErrorsThroughProblemResponse(RESIDE_IN_JSON_VM_MODULE,
			"a failed Action answers problem details from ProblemResponse, which logs the <OP>_FORM_INVALID event");
	}

	private void answerErrorsThroughProblemResponse(DescribedPredicate<JavaClass> module, String reason) {
		noClasses().that(module).and().doNotHaveFullyQualifiedName(PROBLEM_RESPONSE).and().areNotInterfaces()
			.should().accessFieldWhere(DescribedPredicate.describe(
				"Response.Status.BAD_REQUEST or CONFLICT",
				(JavaFieldAccess access) -> access.getTargetOwner().isEquivalentTo(jakarta.ws.rs.core.Response.Status.class)
					&& List.of("BAD_REQUEST", "CONFLICT").contains(access.getName())))
			.orShould().callConstructorWhere(DescribedPredicate.describe(
				"a constructor of BadRequestException",
				(JavaConstructorCall call) -> call.getTargetOwner().isAssignableTo(jakarta.ws.rs.BadRequestException.class)))
			.orShould(nameTheProblemJsonMediaType())
			.because(reason)
			.check(importedClasses);
	}

	/** The media type as a string constant in the class's constant pool, e.g. in {@code @Produces} or {@code type(...)}. */
	private static ArchCondition<JavaClass> nameTheProblemJsonMediaType() {
		return new ArchCondition<>("name \"" + PROBLEM_JSON + "\"") {
			@Override
			public void check(JavaClass javaClass, ConditionEvents events) {
				boolean names = javaClass.getSource()
					.map(source -> {
						try (InputStream in = source.getUri().toURL().openStream()) {
							return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1).contains(PROBLEM_JSON);
						} catch (IOException e) {
							throw new UncheckedIOException(e);
						}
					})
					.orElse(false);
				events.add(new SimpleConditionEvent(javaClass, names, javaClass.getName()
					+ (names ? " names " : " does not name ") + PROBLEM_JSON));
			}
		};
	}

	/**
	 * A body Jackson cannot read fails before the method runs, so only an exception mapper can answer it. Each
	 * receiver that reads a body declares the two unreadable-body mappers inside the class (a global one would also
	 * catch the HTML modules' errors), so the answer is the same problem details as its invalid branch.
	 */
	@Test
	void json_api_receivers_map_unreadable_bodies() {
		classes().that(RESIDE_IN_JSON_API_MODULE).and(READ_A_REQUEST_BODY)
			.should(declareAServerExceptionMapperFor(MISMATCHED_INPUT))
			.andShould(declareAServerExceptionMapperFor(WEB_APPLICATION_EXCEPTION))
			.because("an unreadable body is answered by JsonInputErrors through ProblemResponse.invalidInput")
			.check(importedClasses);
	}

	private static ArchCondition<JavaClass> declareAServerExceptionMapperFor(String exceptionType) {
		String simpleName = exceptionType.substring(exceptionType.lastIndexOf('.') + 1);
		return new ArchCondition<>("declare a @ServerExceptionMapper method for " + simpleName) {
			@Override
			public void check(JavaClass javaClass, ConditionEvents events) {
				boolean found = javaClass.getMethods().stream()
					.filter(method -> method.isAnnotatedWith(SERVER_EXCEPTION_MAPPER))
					.anyMatch(method -> method.getRawParameterTypes().stream().anyMatch(type -> type.getName().equals(exceptionType)));
				events.add(new SimpleConditionEvent(javaClass, found, javaClass.getName()
					+ (found ? " declares" : " does not declare") + " a @ServerExceptionMapper method for " + simpleName));
			}
		};
	}
}
