package org.acme.shop.devsupport;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.lang.conditions.ArchConditions.be;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.ArchConfiguration;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

/**
 * PROTOTYPE (Avro channel): a class generated from an Avro schema is a Wire type. It belongs to the Technology module
 * that reads or writes it (Receiver, outbound Service), never to core, so no Handler or SPI can see it. The Maven
 * module graph already keeps an inbound module's class out of core; what it cannot stop is a schema placed in core
 * (core/src/main/avro), which would make the generated class visible to every slice.
 */
class AvroArchitectureTest {
	private static final String PKG_ROOT = "org.acme.shop";
	private static final String PKG_ROOT_PATH = "/" + PKG_ROOT.replace('.', '/') + "/";
	private static final Pattern TECHNOLOGY_MODULE_PATH = Pattern.compile("/(inbound|outbound)-[^/]+/");
	private static final String AVRO_GENERATED = "org.apache.avro.specific.AvroGenerated";

	private static final ImportOption EXCLUDE_THIRD_PARTY_JARS =
		location -> !location.isJar() || location.contains(PKG_ROOT_PATH);
	private static final ImportOption EXCLUDE_EXTERNAL_SURROGATES =
		location -> !location.contains(PKG_ROOT_PATH + "external/");

	private static final DescribedPredicate<JavaClass> RESIDE_IN_TECHNOLOGY_MODULE = DescribedPredicate.describe(
		"reside in an inbound-* or outbound-* module",
		javaClass -> javaClass.getSource()
			.map(source -> TECHNOLOGY_MODULE_PATH.matcher(source.getUri().toString()).find())
			.orElse(false));

	static JavaClasses importedClasses;

	@BeforeAll
	static void importClasses() {
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForMemberTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForAccessToTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForSupertypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForEnclosingTypes", "0");
		ArchConfiguration.get().setProperty("import.dependencyResolutionProcess.maxIterationsForGenericSignatureTypes", "0");
		importedClasses = new ClassFileImporter(List.of(
			ImportOption.Predefined.DO_NOT_INCLUDE_TESTS, EXCLUDE_THIRD_PARTY_JARS, EXCLUDE_EXTERNAL_SURROGATES
		)).importPackages(PKG_ROOT);
	}

	@Test
	void avro_generated_classes_live_in_a_technology_module() {
		classes().that().areAnnotatedWith(AVRO_GENERATED)
			.should(be(RESIDE_IN_TECHNOLOGY_MODULE))
			.because("a generated Avro class is a Wire type of one Technology module; in core every slice could use it")
			.check(importedClasses);
	}

	@Test
	void only_technology_modules_use_avro() {
		noClasses().that(not(RESIDE_IN_TECHNOLOGY_MODULE))
			.should().dependOnClassesThat().resideInAPackage("org.apache.avro..")
			.orShould().dependOnClassesThat().areAnnotatedWith(AVRO_GENERATED)
			.because("Avro is the wire format of one channel, not part of the domain")
			.check(importedClasses);
	}

	@Test
	void handlers_and_spis_never_see_a_generated_avro_class() {
		noClasses().that().haveSimpleNameEndingWith("Handler").or().haveSimpleNameEndingWith("SPI")
			.should().dependOnClassesThat().areAnnotatedWith(AVRO_GENERATED)
			.orShould().dependOnClassesThat().resideInAPackage("org.apache.avro..")
			.because("a Handler or SPI speaks domain values; the Receiver turns the Wire type into one with parse()")
			.check(importedClasses);
	}
}
