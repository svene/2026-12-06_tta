package org.acme.shop.feature.order;

import io.quarkus.runtime.annotations.RegisterForReflection;

/** View model of the TableOrders route: one table's order form and its orders, side by side in its row. */
@RegisterForReflection
public record TableOrdersVM(int table, OrderFormVM form, TableOrderListVM list) {
}
