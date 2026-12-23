package org.acme.shop.feature.reservation;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * View model of the RestaurantPage route: the reservation form, the requests still waiting for a decision, and the
 * occupied tables.
 */
@RegisterForReflection
public record RestaurantPageVM(ReservationFormVM form, PendingBookingsVM pending, OccupiedTablesVM occupied) {
}
