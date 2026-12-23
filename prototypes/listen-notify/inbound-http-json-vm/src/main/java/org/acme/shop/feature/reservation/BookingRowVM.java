package org.acme.shop.feature.reservation;

import io.quarkus.runtime.annotations.RegisterForReflection;

import java.time.Instant;
import java.util.Locale;

/**
 * One request in the reservation history, as data: the template words it. {@code status} is {@code pending},
 * {@code confirmed}, {@code declined} or {@code ended}; the times are ISO 8601 instants. {@code table} is null until the
 * request is confirmed, {@code decidedAt} until it is decided, {@code endedAt} until the guests left.
 */
@RegisterForReflection
public record BookingRowVM(String requestedAt, String status, String name, int persons, Integer table,
		String decidedAt, String endedAt) {

	static BookingRowVM of(Booking booking) {
		return new BookingRowVM(iso(booking.requestedAt()), booking.status().name().toLowerCase(Locale.ROOT),
			booking.name(), booking.persons(), booking.table(), iso(booking.decidedAt()), iso(booking.endedAt()));
	}

	private static String iso(Instant instant) {
		return instant == null ? null : instant.toString();
	}
}
