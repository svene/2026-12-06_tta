package org.acme.shop.feature.order;

import java.time.Instant;

/**
 * An {@link Order} as the restaurant keeps it: its id, the table that placed it, its {@link OrderStatus} and when it was
 * placed. Immutable: {@link OrderHandler} replaces it on each change.
 */
public record PlacedOrder(long id, int table, String item, int quantity, OrderStatus status, Instant placedAt) {
}
