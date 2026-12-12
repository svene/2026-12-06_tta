package org.acme.shop.feature.order;

/**
 * The wire shape of a message on topic "orders". Everything is text, so a non-number quantity reaches
 * {@link Order#parse(String, String)} and is reported as a violation instead of failing deserialization.
 */
public record OrderMessage(String item, String quantity) {
}
