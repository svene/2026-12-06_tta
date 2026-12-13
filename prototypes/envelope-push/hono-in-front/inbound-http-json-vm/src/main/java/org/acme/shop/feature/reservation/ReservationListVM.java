package org.acme.shop.feature.reservation;

import java.util.List;

/** View model of the ReservationList route: every accepted reservation, oldest first. */
public record ReservationListVM(List<ReservationListItemVM> items) {

	static ReservationListVM of(List<Reservation> reservations) {
		return new ReservationListVM(reservations.stream().map(r -> new ReservationListItemVM(r.name(), r.persons())).toList());
	}
}
