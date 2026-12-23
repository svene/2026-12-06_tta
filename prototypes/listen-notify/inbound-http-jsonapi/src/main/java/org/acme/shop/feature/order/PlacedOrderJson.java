package org.acme.shop.feature.order;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * The Wire type of a {@link PlacedOrder}: the status as its
 * name, the time as ISO-8601 text.
 */
@RegisterForReflection
public record PlacedOrderJson(long id, int table, String item, int quantity, String status, String placedAt) {

    static PlacedOrderJson of(PlacedOrder order) {
        return new PlacedOrderJson(order.id(), order.table(), order.item(), order.quantity(), order.status().name(),
            order.placedAt().toString());
    }
}
