package org.acme.shop.feature.reservation;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.runtime.annotations.RegisterForReflection;

import java.time.Instant;

/**
 * The Wire type of a {@link Booking}: the status as its name, the
 * times as ISO-8601 text. A {@code table}, {@code decidedAt} or {@code endedAt} not set yet is left out of the JSON.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@RegisterForReflection
public record BookingJson(long id, String name, int persons, String status, Integer table,
                          String requestedAt, String decidedAt, String endedAt) {

    static BookingJson of(Booking booking) {
        return new BookingJson(booking.id(), booking.name(), booking.persons(), booking.status().name(), booking.table(),
            text(booking.requestedAt()), text(booking.decidedAt()), text(booking.endedAt()));
    }

    private static String text(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
