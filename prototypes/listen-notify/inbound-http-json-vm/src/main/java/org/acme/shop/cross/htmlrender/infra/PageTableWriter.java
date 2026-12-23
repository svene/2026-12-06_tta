package org.acme.shop.cross.htmlrender.infra;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Writes the Page table into TypeScript: run by exec-maven-plugin in process-classes, after typescript-generator has
 * written the {@code UiPage} and {@code UiRouteName} unions and before {@code tsc --noEmit}. Arguments: the enum
 * implementing {@link UiPageDefinition} and the output file.
 * <p>
 * The table is {@code as const}, so {@code satisfies Record<UiPage, PageEntry>} in app/pages.ts checks every route name
 * against the {@code UiRouteName} union, every key against the {@code UiPage} union, and every title, a Message code,
 * against the codes of {@code en.json} ({@code generated/types/message-codes.ts}).
 */
public final class PageTableWriter {

    private PageTableWriter() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("usage: PageTableWriter <UiPage enum class> <output .ts file>");
        }
        Class<?> type = Class.forName(args[0]);
        Object[] constants = type.getEnumConstants();
        if (constants == null || !UiPageDefinition.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException(args[0] + " is not an enum implementing UiPageDefinition");
        }
        List<UiPageDefinition> pages = Arrays.stream(constants).map(UiPageDefinition.class::cast).toList();
        write(Path.of(args[1]), typeScript(pages, type.getName()));
    }

    static String typeScript(List<? extends UiPageDefinition> pages, String source) {
        String entries = pages.stream()
            .map(page -> "\t" + page.name() + ": {path: " + quote(page.path()) + ", title: " + quote(page.title())
                + ", routes: [" + page.routes().stream().map(PageTableWriter::route).collect(Collectors.joining(", ")) + "]},")
            .collect(Collectors.joining("\n"));
        return "// Generated from " + source + " by " + PageTableWriter.class.getName() + ": do not edit.\n"
            + "export const uiPages = {\n" + entries + (entries.isEmpty() ? "" : "\n") + "} as const;\n";
    }

    private static String route(PageRoute route) {
        return "{name: " + quote(route.route().name()) + (route.query() == null ? "" : ", query: " + quote(route.query())) + "}";
    }

    /** A JSON string literal, which is a valid TypeScript one. */
    static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> out.append(c < 0x20 || c == '\u2028' || c == '\u2029' ? String.format("\\u%04x", (int) c) : String.valueOf(c));
            }
        }
        return out.append('"').toString();
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        if (Files.exists(file) && Files.readString(file).equals(text)) return; // unchanged: no restart of watchers
        Files.writeString(file, text);
    }
}
