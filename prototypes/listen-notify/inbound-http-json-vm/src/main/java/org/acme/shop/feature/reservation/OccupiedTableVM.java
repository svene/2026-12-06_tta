package org.acme.shop.feature.reservation;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * One occupied table, as data: its number and seats, the id of the booking that sits there, and the guests. The
 * template words it, "Table 3 (4 seats): Miller, 3 persons".
 */
@RegisterForReflection
public record OccupiedTableVM(int number, int seats, long booking, String name, int persons) {
}
