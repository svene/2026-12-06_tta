package org.acme.shop.devsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Checks how this multi-module project is set up for Quarkus, as opposed to {@link ArchitectureTest}, which checks
 * the Triptych architecture. Each test here guards a Quarkus convention that would otherwise fail late or silently.
 * <p>
 * Runs with app-server as the working directory, as surefire and IDEs do for a Maven module.
 */
class QuarkusConventionsTest {
	private static final Pattern MODULE_ENTRY = Pattern.compile("<module>\\s*([^<\\s]+)\\s*</module>");

	/** The project root: the parent of app-server. */
	private static final Path ROOT = Path.of("").toAbsolutePath().getParent();

	/**
	 * Every module except app-server must be a bean archive, or Quarkus silently skips its CDI beans. A
	 * {@code META-INF/beans.xml} does that whether Maven or an IDE compiled the module (a {@code jandex.idx} only
	 * a Maven build writes). Reads the module list from the parent pom, so a module added later is covered too.
	 */
	@Test
	void every_module_is_a_bean_archive() throws IOException {
		List<String> missing = modules().stream()
			.filter(module -> !module.equals("app-server"))
			// PROTOTYPE tta#59: a build-time module, never on the runtime class path
			.filter(module -> !module.equals("validation-processor"))
			.filter(module -> !Files.isRegularFile(ROOT.resolve(module).resolve("src/main/resources/META-INF/beans.xml")))
			.toList();
		assertTrue(missing.isEmpty(), "modules without src/main/resources/META-INF/beans.xml (Quarkus would not"
			+ " discover their beans; copy it from another module): " + missing);
	}

	/** The modules the parent pom lists. */
	private static List<String> modules() throws IOException {
		Path parentPom = ROOT.resolve("pom.xml");
		assertTrue(Files.isRegularFile(parentPom), "no parent pom at " + parentPom + "; run from app-server");
		return MODULE_ENTRY.matcher(Files.readString(parentPom)).results().map(m -> m.group(1)).toList();
	}
}
