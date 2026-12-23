package org.acme.shop.feature.order;

import java.util.List;

/** Outbound port: the orders, shared by all replicas. Every method commits before it returns. */
public interface OrderSPI {

    PlacedOrder add(int table, Order order, OrderStatus status);

    /** Oldest first. */
    List<PlacedOrder> all();

    int removeOf(int table);
}
