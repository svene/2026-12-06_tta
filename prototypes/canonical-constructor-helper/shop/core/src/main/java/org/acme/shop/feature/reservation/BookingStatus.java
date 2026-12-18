package org.acme.shop.feature.reservation;

/** Where a {@link Booking} stands: waiting for a table, seated, turned away, or the guests have left. */
public enum BookingStatus {
    PENDING, CONFIRMED, DECLINED, ENDED
}
