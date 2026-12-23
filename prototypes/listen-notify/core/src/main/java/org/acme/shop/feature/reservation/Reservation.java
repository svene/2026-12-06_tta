package org.acme.shop.feature.reservation;

/**
 * The reservation slice's domain value: a guest's request for a table for a number of persons, what
 * {@link ReservationHandler#request} takes instead of raw input. With the validation Technique, it gets constraints on
 * its components and a {@code parse()}.
 */
public record Reservation(String name, int persons) {
}
