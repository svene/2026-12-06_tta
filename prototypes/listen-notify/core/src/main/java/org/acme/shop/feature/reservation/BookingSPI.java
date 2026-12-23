package org.acme.shop.feature.reservation;

import java.util.List;
import java.util.Optional;

/** Outbound port: the bookings, shared by all replicas. Every method commits before it returns. */
public interface BookingSPI {

    /** Stores the reservation as {@link BookingStatus#PENDING}. */
    Booking add(Reservation reservation);

    /** Oldest first. */
    List<Booking> all();

    Optional<Booking> find(long id);

    /** Stores the changed booking if its stored status is still {@code expected}; else changes nothing: false. */
    boolean replace(Booking booking, BookingStatus expected);
}
