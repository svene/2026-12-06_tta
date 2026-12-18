package org.acme.shop.cross.problem;

import java.net.URI;

/**
 * The closed set of the application's own problem types. A client switches on the type's URI, never on text, so a
 * URI never changes once published; no page needs to exist at it. Errors whose status says it all (404, 405, 500)
 * use {@code about:blank} instead, through {@link ProblemResponse#aboutBlank}. A new Business rule adds its constant here, with status 409.
 */
public enum ProblemType {
    INVALID_INPUT(400, "invalid-input", "Invalid input"),
    /** The restaurant's Business rule: nobody sits at the table, so it takes no orders and nobody can leave it. */
    TABLE_NOT_OCCUPIED(409, "table-not-occupied", "Table not occupied");

    private final int status;
    private final String name;
    private final String title;

    ProblemType(int status, String name, String title) {
        this.status = status;
        this.name = name;
        this.title = title;
    }

    public int status() {
        return status;
    }

    /** The type's URI: the configured base ({@code problem.base-uri}) plus its name. */
    public URI uri(String base) {
        return URI.create(base.endsWith("/") ? base + name : base + "/" + name);
    }

    public String title() {
        return title;
    }
}
