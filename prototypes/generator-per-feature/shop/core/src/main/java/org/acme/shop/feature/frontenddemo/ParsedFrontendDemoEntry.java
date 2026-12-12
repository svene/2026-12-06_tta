package org.acme.shop.feature.frontenddemo;

import jakarta.validation.ConstraintViolation;

import java.util.Set;

/**
 * The result of {@link FrontendDemoEntry#parse}: the {@link FrontendDemoEntry} itself, or {@link Invalid} with every
 * violation. A top-level file of its own: a record cannot implement an interface nested inside itself.
 */
public sealed interface ParsedFrontendDemoEntry permits FrontendDemoEntry, ParsedFrontendDemoEntry.Invalid {

    record Invalid(Set<ConstraintViolation<FrontendDemoEntry>> violations) implements ParsedFrontendDemoEntry {
    }
}
