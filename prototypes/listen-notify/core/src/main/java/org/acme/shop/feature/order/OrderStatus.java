package org.acme.shop.feature.order;

/** Where a {@link PlacedOrder} stands: on its way to the kitchen, or arrived there. */
public enum OrderStatus {
    SENT, IN_KITCHEN
}
