package org.acme.shop.feature.order;

import io.quarkus.runtime.annotations.RegisterForReflection;

import java.util.Locale;

/**
 * One order, as data: its table, how many of what, and its status, {@code sent} (on its way through Kafka) or
 * {@code in_kitchen}. The templates word the status.
 */
@RegisterForReflection
public record OrderLineVM(long id, int table, int quantity, String item, String status) {

	static OrderLineVM of(PlacedOrder order) {
		return new OrderLineVM(order.id(), order.table(), order.quantity(), order.item(),
			order.status().name().toLowerCase(Locale.ROOT));
	}
}
