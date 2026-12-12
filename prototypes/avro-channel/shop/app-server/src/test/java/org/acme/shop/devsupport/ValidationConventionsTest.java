package org.acme.shop.devsupport;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the files around this project's input validation technique (see the "Input validation" link in README.md)
 * that {@code ValidationArchitectureTest} cannot see in the bytecode: that test still runs, core declares the
 * Quarkus validator extension itself, and the README keeps the link to the technique.
 * <p>
 * Runs with app-server as the working directory, as surefire and IDEs do for a Maven module.
 */
class ValidationConventionsTest {
	private static final Path ROOT = Path.of("").toAbsolutePath().getParent();
	private static final Pattern ARCHITECTURE_SECTION = Pattern.compile("(?ms)^## Architecture$(.*?)(?=^## |\\z)");

	@Test
	void validation_architecture_test_is_not_disabled() throws IOException {
		Path test = ROOT.resolve("app-server/src/test/java/org/acme/shop/devsupport/ValidationArchitectureTest.java");
		assertTrue(Files.isRegularFile(test),
			"ValidationArchitectureTest.java is missing: it keeps inbound adapters on parse(...); restore it");
		assertFalse(Files.readString(test).contains("@Disabled"),
			"ValidationArchitectureTest is @Disabled: fix the code it reports instead of switching the test off");
	}

	@Test
	void core_brings_its_own_validator() throws IOException {
		assertTrue(Files.readString(ROOT.resolve("core/pom.xml")).contains("<artifactId>quarkus-hibernate-validator</artifactId>"),
			"core/pom.xml lacks quarkus-hibernate-validator: the domain values in core validate with Bean Validation,"
				+ " and core declares the Quarkus extension for it itself (not plain Hibernate Validator); add the dependency");
	}

	@Test
	void validation_guide_stays_linked_from_the_architecture_section() throws IOException {
		Matcher section = ARCHITECTURE_SECTION.matcher(Files.readString(ROOT.resolve("README.md")));
		assertTrue(section.find(), "README.md has no \"## Architecture\" section; restore it");
		assertTrue(section.group(1).contains("/docs/techniques/validation/README.md)"),
			"the \"## Architecture\" section of README.md no longer links the input validation guide (docs/techniques/validation/README.md in the tta repo); restore the link");
	}
}
