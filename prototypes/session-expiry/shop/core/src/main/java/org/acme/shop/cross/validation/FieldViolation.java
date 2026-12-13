package org.acme.shop.cross.validation;

import java.util.List;

/**
 * One violation of the input as the boundaries report it: the path to the offending value from the input's root
 * (e.g. {@code [persons]}; empty for the whole input) and its message. The JSON API reports the path as a JSON
 * Pointer. The validation Technique adds {@code of(violations)}, which builds these from a {@code parse()}'s
 * violations.
 */
public record FieldViolation(List<String> path, String message) {

    /** The last node of the path, e.g. {@code persons}; empty for the whole input. */
    public String field() {
        return path.isEmpty() ? "" : path.getLast();
    }
}
