package org.acme.shop.feature.reservation;

import java.time.Instant;

/**
 * A {@link Reservation} as the restaurant keeps it: its id, its {@link BookingStatus}, the table it got (null unless
 * confirmed or ended), and when it was requested, decided (null while pending) and ended (null unless ended).
 * Immutable: {@link ReservationHandler} replaces it on each change.
 */
public record Booking(long id, String name, int persons, BookingStatus status, Integer table,
                      Instant requestedAt, Instant decidedAt, Instant endedAt) {
}
