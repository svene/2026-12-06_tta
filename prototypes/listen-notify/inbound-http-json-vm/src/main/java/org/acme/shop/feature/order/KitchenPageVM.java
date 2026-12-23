package org.acme.shop.feature.order;

import io.quarkus.runtime.annotations.RegisterForReflection;

/** View model of the KitchenPage route: the orders the kitchen sees. */
@RegisterForReflection
public record KitchenPageVM(KitchenOrdersVM orders) {
}
