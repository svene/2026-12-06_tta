package org.acme.shop.cross.problem;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.net.URI;
import java.util.Map;

/**
 * The body of every error the application answers: RFC 9457 problem details, content type
 * {@code application/problem+json}. Built by {@link ProblemResponse}; a null {@code detail} or {@code instance} and
 * an empty extension map are left out of the JSON.
 *
 * @param extensions the type's own members, e.g. {@code errors} for invalid input, written at the top level
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProblemDetail(URI type, String title, int status, String detail, URI instance,
                            @JsonAnyGetter Map<String, Object> extensions) {

    /** One entry of {@code errors}: a violation's message and a JSON Pointer (URI fragment) to the offending value. */
    public record Error(String detail, String pointer) {
    }
}
