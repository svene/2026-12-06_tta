package org.acme.shop.feature.reservation;

import io.quarkus.runtime.annotations.RegisterForReflection;
import org.acme.shop.cross.table.TableState;

import java.util.Comparator;
import java.util.List;

/** View model of the OccupiedTables route: every table somebody sits at (a confirmed booking), by number. */
@RegisterForReflection
public record OccupiedTablesVM(List<OccupiedTableVM> items) {

	static OccupiedTablesVM of(List<Booking> bookings, List<TableState> tables) {
		return new OccupiedTablesVM(bookings.stream()
			.filter(booking -> booking.status() == BookingStatus.CONFIRMED)
			.sorted(Comparator.comparing(Booking::table))
			.map(booking -> new OccupiedTableVM(booking.table(), tables.get(booking.table() - 1).table().seats(),
				booking.id(), booking.name(), booking.persons()))
			.toList());
	}
}
