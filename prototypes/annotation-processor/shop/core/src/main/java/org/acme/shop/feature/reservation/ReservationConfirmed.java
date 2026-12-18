package org.acme.shop.feature.reservation;

/**
 * The CDI event {@link ReservationHandler#decide} fires once the restaurant has decided a pending booking, also when it
 * declined: the booking with this id says which. Lets a UI tell its open pages without core knowing about them.
 */
public record ReservationConfirmed(long id) {
}
