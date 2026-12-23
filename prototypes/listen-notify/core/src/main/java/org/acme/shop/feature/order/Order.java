package org.acme.shop.feature.order;

/**
 * The order slice's domain value: a quantity of one item, what {@link OrderHandler#place} takes instead of raw input.
 * With the validation Technique, it gets constraints on its components and a {@code parse()}.
 */
public record Order(String item, int quantity) {
}
