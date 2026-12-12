package org.acme.shop.cross.jsonapi;

import org.acme.shop.cross.problem.ProblemResponse;
import org.acme.shop.cross.validation.FieldViolation;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import jakarta.ws.rs.WebApplicationException;

import java.util.List;
import java.util.Optional;

/**
 * A request body Jackson cannot read, as violations: this happens before a receiver's method runs, so every receiver
 * that reads a JSON body declares two {@code @ServerExceptionMapper} methods (inside the class, so they apply to it
 * only) that delegate here and answer through {@link ProblemResponse#invalidInput}. This is deserialization, not
 * validation. With a Text wire type every scalar is read as text, so the messages speak of the contract, not of the
 * Java type.
 */
public final class JsonInputErrors {

    private JsonInputErrors() {
    }

    /** An object or an array where a single value belongs, at its JSON path; the empty path for the whole body. */
    public static List<FieldViolation> of(MismatchedInputException e) {
        return List.of(new FieldViolation(pathOf(e), "must be a single value"));
    }

    /**
     * Quarkus wraps JSON it cannot tokenize in a {@code WebApplicationException}: that is "must be valid JSON" for the
     * whole body. Any other one (a 404, a 406, ...) is empty, so the caller answers it with
     * {@link ProblemResponse#aboutBlank}.
     */
    public static Optional<List<FieldViolation>> of(WebApplicationException e) {
        return switch (e.getCause()) {
            case JsonParseException ignored -> Optional.of(List.of(new FieldViolation(List.of(), "must be valid JSON")));
            case MismatchedInputException mismatched -> Optional.of(of(mismatched));
            case null, default -> Optional.empty();
        };
    }

    private static List<String> pathOf(JsonMappingException e) {
        return e.getPath().stream()
            .map(reference -> reference.getFieldName() != null ? reference.getFieldName() : String.valueOf(reference.getIndex()))
            .toList();
    }
}
