package org.acme.shop.feature.order;

import jakarta.validation.ConstraintViolation;

import java.util.Set;

/**
 * The result of {@link Order#parse}: the {@link Order} itself, or {@link Invalid} with every violation.
 * A top-level file of its own: a record cannot implement an interface nested inside itself (cyclic inheritance).
 */
public sealed interface ParsedOrder permits Order, ParsedOrder.Invalid {

    record Invalid(Set<ConstraintViolation<Order>> violations) implements ParsedOrder {
    }
}
