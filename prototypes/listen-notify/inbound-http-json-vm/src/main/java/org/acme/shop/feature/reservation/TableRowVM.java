package org.acme.shop.feature.reservation;

import io.quarkus.runtime.annotations.RegisterForReflection;

/** One table, as data: its number, its seats and who sits there; {@code name} is null while the table is free. */
@RegisterForReflection
public record TableRowVM(int number, int seats, String name, int persons) {
}
