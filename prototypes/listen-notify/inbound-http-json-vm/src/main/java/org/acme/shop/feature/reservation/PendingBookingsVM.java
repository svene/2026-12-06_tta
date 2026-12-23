package org.acme.shop.feature.reservation;

import io.quarkus.runtime.annotations.RegisterForReflection;

import java.time.Instant;
import java.util.List;

/** View model of the PendingBookings route: every request the restaurant has not decided yet, oldest first. */
@RegisterForReflection
public record PendingBookingsVM(List<PendingBookingVM> items) {

	static PendingBookingsVM of(List<Booking> bookings, Instant now) {
		return new PendingBookingsVM(bookings.stream()
			.filter(booking -> booking.status() == BookingStatus.PENDING)
			.map(booking -> PendingBookingVM.of(booking, now))
			.toList());
	}
}
