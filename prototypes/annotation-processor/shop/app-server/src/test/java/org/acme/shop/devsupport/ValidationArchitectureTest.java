package org.acme.shop.devsupport;

// Provenance: svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech@b2f8493 app-server/.../devsupport/ArchitectureTest.java (the parse rule only); owned by this project from here on.

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.type;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.ArchConfiguration;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Checks this project's input validation technique, "parse, don't validate" (see the "Input validation" link in
 * README.md): a domain value with constraints implements a {@code Parsed*} sealed interface, and untrusted input
 * reaches it only through its {@code parse(...)}, never through its constructor. The constructor throws on
 * invalid data; calling it at a boundary would turn bad input into a 500 instead of a reported violation. The other
 * rules keep the shape the same everywhere: constraints live on the domain value and are checked by
 * {@code ConstructorValidation}, and every boundary reports violations through the shared mappers.
 * <p>
 * The scan is set up as in {@code ArchitectureTest}: project JARs included, the module taken from the class file's
 * location.
 */
class ValidationArchitectureTest {
	private static final String PKG_ROOT = "org.acme.shop";
	private static final String PKG_ROOT_PATH = "/" + PKG_ROOT.replace('.', '/') + "/";
	private static final Pattern INBOUND_MODULE_PATH = Pattern.compile("/inbound-[^/]+/");
	private static final String CONSTRUCTOR_VALIDATION = PKG_ROOT + ".cross.validation.ConstructorValidation";


	private static final ImportOption EXCLUDE_THIRD_PARTY_JARS =
		location -> !location.isJar() || location.contains(PKG_ROOT_PATH);

	private static final DescribedPredicate<JavaClass> RESIDE_IN_INBOUND_MODULE = DescribedPredicate.describe(
		"reside in an inbound-* module",
		javaClass -> javaClass.getSource()
			.map(source -> INBOUND_MODULE_PATH.matcher(source.getUri().toString()).find())
			.orElse(false)
	);

	/** A domain value: implements a {@code Parsed*} interface, but is not that interface's own {@code Invalid}. */
	private static final DescribedPredicate<JavaClass> ARE_PARSED_DOMAIN_VALUES = DescribedPredicate.describe(
		"are domain values that implement a Parsed* interface",
		javaClass -> implementsParsedInterface(javaClass)
			&& javaClass.getEnclosingClass().map(enclosing -> !isParsedInterface(enclosing)).orElse(true)
	);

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

	/**
	 * Inbound adapters receive untrusted input, so they build domain values with {@code parse(...)} and switch over
	 * the result. Covers every class of an inbound-* module, so a mapper a receiver delegates to cannot slip through.
	 */
	@Test
	void inbound_adapters_construct_domain_values_only_via_parse() {
		DescribedPredicate<JavaConstructorCall> constructsParsedDomainValue = DescribedPredicate.describe(
			"a constructor of a Parsed* domain value",
			call -> implementsParsedInterface(call.getTargetOwner())
		);
		noClasses().that(RESIDE_IN_INBOUND_MODULE)
			.should().callConstructorWhere(constructsParsedDomainValue)
			.because("untrusted input must go through parse(), see the \"Input validation\" link in README.md")
			.check(importedClasses);
	}

	/**
	 * The domain value owns its constraints. {@code @Valid} or a constraint on a receiver's parameter or its Wire type
	 * would check a second, drifting copy of them, and would answer with Bean Validation's own 400 instead of the
	 * reported violations of {@code parse(...)}.
	 */
	@Test
	void inbound_adapters_declare_no_constraints() {
		noClasses().that(RESIDE_IN_INBOUND_MODULE)
			.should().dependOnClassesThat(resideInAnyPackage("jakarta.validation.constraints..", "org.hibernate.validator.constraints..")
				.or(type(jakarta.validation.Valid.class)))
			.because("constraints sit on the domain value and are checked by its parse(), see the \"Input validation\" link in README.md")
			.check(importedClasses);
	}

	/** Every domain value offers the way in that the inbound rule above demands. */
	@Test
	void domain_values_have_a_static_parse() {
		classes().that(ARE_PARSED_DOMAIN_VALUES)
			.should(declareAStaticParseReturningTheirParsedInterface())
			.because("untrusted input reaches a domain value only through parse(), see the \"Input validation\" link in README.md")
			.check(importedClasses);
	}

	/** One way to check constraints: the annotations on the constructor, read by {@code ConstructorValidation}. */
	@Test
	void domain_values_validate_with_constructor_validation() {
		classes().that(ARE_PARSED_DOMAIN_VALUES)
			.should(callConstructorValidation())
			.because("hand-written checks in parse() drift from the constraints on the components; use ConstructorValidation.validateParameters")
			.check(importedClasses);
	}

	/**
	 * Boundaries turn violations into paths and messages only through {@code FieldViolation.of}, so every boundary
	 * names the values the same way and in the same order.
	 */
	@Test
	void inbound_adapters_map_violations_through_the_shared_mappers() {
		noClasses().that(RESIDE_IN_INBOUND_MODULE)
			.should().accessTargetWhere(DescribedPredicate.describe(
				"a method of ConstraintViolation or of its property path, called or referenced",
				(JavaAccess<?> access) -> access.getTargetOwner().getName().equals("jakarta.validation.ConstraintViolation")
					|| access.getTargetOwner().getName().startsWith("jakarta.validation.Path")))
			.because("violations are mapped by FieldViolation.of")
			.check(importedClasses);
	}

	private static ArchCondition<JavaClass> declareAStaticParseReturningTheirParsedInterface() {
		return new ArchCondition<>("declare a public static parse(...) that returns their Parsed* interface") {
			@Override
			public void check(JavaClass javaClass, ConditionEvents events) {
				// PROTOTYPE tta#59: a generated Parsed* interface carries parse(...) as statics; look there too
				boolean found = java.util.stream.Stream.concat(javaClass.getMethods().stream(),
						javaClass.getRawInterfaces().stream().filter(ValidationArchitectureTest::isParsedInterface)
							.flatMap(parsed -> parsed.getMethods().stream()))
					.filter(method -> method.getName().equals("parse"))
					.filter(method -> method.getModifiers().containsAll(List.of(JavaModifier.PUBLIC, JavaModifier.STATIC)))
					.map(JavaMethod::getRawReturnType)
					.anyMatch(returnType -> isParsedInterface(returnType) && javaClass.isAssignableTo(returnType.getName()));
				events.add(new SimpleConditionEvent(javaClass, found, javaClass.getName()
					+ (found ? " declares" : " does not declare") + " a public static parse(...) returning its Parsed* interface"));
			}
		};
	}

	private static ArchCondition<JavaClass> callConstructorValidation() {
		return new ArchCondition<>("call ConstructorValidation.validateParameters") {
			@Override
			public void check(JavaClass javaClass, ConditionEvents events) {
				boolean found = javaClass.getMethodCallsFromSelf().stream()
					.anyMatch(call -> call.getTargetOwner().getName().equals(CONSTRUCTOR_VALIDATION)
						&& call.getName().equals("validateParameters"))
					// PROTOTYPE tta#59: or through its generated XxxConstraints
					|| javaClass.getMethodCallsFromSelf().stream()
					.anyMatch(call -> call.getTargetOwner().getName().equals(javaClass.getName() + "Constraints")
						&& call.getName().equals("requireValid"));
				events.add(new SimpleConditionEvent(javaClass, found, javaClass.getName()
					+ (found ? " calls" : " does not call") + " ConstructorValidation.validateParameters"));
			}
		};
	}

	private static boolean implementsParsedInterface(JavaClass javaClass) {
		return javaClass.getAllRawInterfaces().stream().anyMatch(ValidationArchitectureTest::isParsedInterface);
	}

	private static boolean isParsedInterface(JavaClass javaClass) {
		return javaClass.isInterface() && javaClass.getSimpleName().startsWith("Parsed");
	}
}
