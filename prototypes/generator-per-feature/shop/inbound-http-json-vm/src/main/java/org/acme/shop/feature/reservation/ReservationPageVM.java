package org.acme.shop.feature.reservation;

/** View model of the ReservationPage route: the whole page, composed of its two components' view models. */
public record ReservationPageVM(ReservationListVM list, ReservationFormVM form) {
}
