package org.acme.shop.cross.htmlrender.infra;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The shell and the bundle belong together: {@code bundle.mjs} writes both. Runs with the module as the working
 * directory, as surefire and IDEs do.
 */
class ShellUnitTest {

    private static final Pattern BUNDLE = Pattern.compile("\"/js/hono/([^\"]+)\"");

    @Test
    void shell_namesTheOneBundleThereIs() throws IOException {
        List<String> named = BUNDLE.matcher(Shell.html()).results().map(match -> match.group(1)).toList();
        List<String> built;
        try (Stream<Path> files = Files.list(Path.of("target/classes/META-INF/resources/js/hono"))) {
            built = files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".js")).toList();
        }
        assertThat(built).hasSize(1).first().asString().matches("hx-hono-[A-Z0-9]+\\.js");
        assertThat(named).isEqualTo(built);
    }
}
