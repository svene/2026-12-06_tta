package org.acme.shop.feature.reservation;

/**
 * The Wire type of a reservation's request body: a Text
 * wire type, so every value is text and a non-number persons value is reported as a violation, not a 400 from Jackson.
 */
public record ReservationRequest(String name, String persons) {
}
