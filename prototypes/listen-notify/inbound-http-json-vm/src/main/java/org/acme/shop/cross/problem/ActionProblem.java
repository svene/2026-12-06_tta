package org.acme.shop.cross.problem;

import io.github.svene.tta.http.ProblemType;

import java.net.URI;

/**
 * The Business-rule problems the Actions of the view-model module answers; invalid input is the library's {@link ProblemType#INVALID_INPUT}. A
 * client switches on the type's URI, never on text, so a URI never changes once published. A new Business rule adds
 * its constant here, with status 409, and in the other HTTP module's enum if that module answers it too.
 */
public enum ActionProblem implements ProblemType {
    /** The restaurant's Business rule: nobody sits at the table, so it takes no orders and nobody can leave it. */
    TABLE_NOT_OCCUPIED(409, "table-not-occupied", "Table not occupied");

    private final int status;
    private final String slug;
    private final String title;

    ActionProblem(int status, String slug, String title) {
        this.status = status;
        this.slug = slug;
        this.title = title;
    }

    @Override
    public int status() {
        return status;
    }

    @Override
    public URI uri(String base) {
        return ProblemType.uri(base, slug);
    }

    @Override
    public String title() {
        return title;
    }
}
