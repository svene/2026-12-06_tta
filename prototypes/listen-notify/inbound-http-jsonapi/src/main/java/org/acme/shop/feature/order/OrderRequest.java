package org.acme.shop.feature.order;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * The Wire type of an order's request body: a Text wire type, so
 * every value is text and a non-number quantity is reported as a violation, not a 400 from Jackson.
 */
@RegisterForReflection
public record OrderRequest(String item, String quantity) {
}
