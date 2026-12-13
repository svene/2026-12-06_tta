package org.acme.shop.feature.reservation;

/**
 * The reservation slice's domain value: what {@link ReservationHandler#accept} takes instead of raw input.
 * With the validation Technique, it gets constraints on its components and a {@code parse()}.
 */
public record Reservation(String name, int persons) {
}
