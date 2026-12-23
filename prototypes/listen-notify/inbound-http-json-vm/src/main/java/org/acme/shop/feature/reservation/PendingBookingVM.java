package org.acme.shop.feature.reservation;

import io.quarkus.runtime.annotations.RegisterForReflection;

import java.time.Duration;
import java.time.Instant;

/**
 * View model of the PendingBooking route: one request and its {@code state}, {@code waiting}, {@code confirmed} or
 * {@code declined}. While waiting the row re-fetches itself; once decided it stops: a confirmed request re-fetches the
 * occupied tables, a declined one shows why. It carries data, the template words it. {@code waitingSeconds} is the time
 * since the request; {@code table} is null unless the request is confirmed.
 */
@RegisterForReflection
public record PendingBookingVM(long id, String state, String name, int persons, long waitingSeconds, Integer table) {

	public static PendingBookingVM of(Booking booking, Instant now) {
		String state = switch (booking.status()) {
			case PENDING -> "waiting";
			case CONFIRMED, ENDED -> "confirmed";
			case DECLINED -> "declined";
		};
		return new PendingBookingVM(booking.id(), state, booking.name(), booking.persons(),
			Duration.between(booking.requestedAt(), now).toSeconds(), booking.table());
	}
}
