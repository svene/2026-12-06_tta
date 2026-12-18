package org.acme.shop.feature.reservation;

import jakarta.validation.ConstraintViolation;

import java.util.Set;

/**
 * The result of {@link Reservation#parse}: the {@link Reservation} itself, or {@link Invalid} with every violation.
 * A top-level file of its own: a record cannot implement an interface nested inside itself (cyclic inheritance).
 */
public sealed interface ParsedReservation permits Reservation, ParsedReservation.Invalid {

    record Invalid(Set<ConstraintViolation<Reservation>> violations) implements ParsedReservation {
    }
}
