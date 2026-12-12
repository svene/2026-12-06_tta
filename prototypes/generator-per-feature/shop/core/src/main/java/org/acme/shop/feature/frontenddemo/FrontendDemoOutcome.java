package org.acme.shop.feature.frontenddemo;

/**
 * The answer of {@link FrontendDemoHandler#submit}: accepted, or refused by the Business rule. A Business rule is an
 * outcome, not an exception; the Receiver turns {@link NameTaken} into a 409.
 */
public sealed interface FrontendDemoOutcome {

    record Submitted(FrontendDemoEntry entry) implements FrontendDemoOutcome {
    }

    /** The name is already in use: the Business rule depends on the current state, so only the Handler can decide it. */
    record NameTaken(String name) implements FrontendDemoOutcome {
    }
}
