package org.acme.shop.feature.order;

import io.quarkus.runtime.annotations.RegisterForReflection;

import java.util.List;

/** View model of the TableOrderList route: one table's orders, oldest first. */
@RegisterForReflection
public record TableOrderListVM(int table, List<OrderLineVM> items) {

	static TableOrderListVM of(int table, List<PlacedOrder> orders) {
		return new TableOrderListVM(table, orders.stream().map(OrderLineVM::of).toList());
	}
}
