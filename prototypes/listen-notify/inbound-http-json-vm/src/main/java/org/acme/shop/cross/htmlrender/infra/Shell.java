package org.acme.shop.cross.htmlrender.infra;

import io.quarkus.runtime.LaunchMode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The shell: the one HTML document of the UI, which every Page URL answers. Its source is
 * {@code src/main/shell/index.html}; {@code bundle.mjs} writes the copy read here, which names the bundle
 * {@code hx-hono-<hash>.js}. It lies outside {@code META-INF/resources}, so it has no URL of its own.
 */
public final class Shell {

    /**
     * The {@code Cache-Control} of every Page URL: a browser asks again on each load, so after a deploy it gets the shell
     * that names the new bundle.
     */
    public static final String CACHE_CONTROL = "no-cache";

    private static final String RESOURCE = "/shell/index.html";
    private static final Pattern BUNDLE = Pattern.compile("\"/js/hono/hx-hono-([A-Z0-9]+)\\.js\"");
    private static final String HTML = read();
    private static final String BUNDLE_VERSION = bundleVersion(HTML);

    private Shell() {
    }

    /** Read once; in dev mode on every call, since a rebuild of the bundle restarts nothing. */
    public static String html() {
        return LaunchMode.current() == LaunchMode.DEVELOPMENT ? read() : HTML;
    }

    /** The Bundle version, the hash in the name of the bundle the shell loads; read when {@link #html()} is. */
    public static String bundleVersion() {
        return LaunchMode.current() == LaunchMode.DEVELOPMENT ? bundleVersion(read()) : BUNDLE_VERSION;
    }

    private static String bundleVersion(String html) {
        Matcher bundle = BUNDLE.matcher(html);
        if (!bundle.find()) {
            throw new IllegalStateException(RESOURCE + " loads no " + BUNDLE + ": npm run build writes it");
        }
        return bundle.group(1);
    }

    private static String read() {
        try (InputStream in = Shell.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("no " + RESOURCE + " on the classpath: npm run build writes it");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
