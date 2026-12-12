package org.acme.shop.feature.reservation;

import org.acme.shop.cross.htmlrender.infra.FieldConstraints;

import java.util.Map;

/**
 * View model of the ReservationForm route: the Field constraints, input attributes per field name, which the template
 * spreads onto each input with {@code attrs(...)} so the browser blocks what it can before a request is sent. Nothing
 * else: a rejected submit keeps the form as typed, and the form-problems extension shows the server's violations on
 * its fields. They are read from the constraints of {@link Reservation}, so the form and {@code parse()} cannot drift.
 */
public record ReservationFormVM(Map<String, Map<String, String>> constraints) {

	public static final ReservationFormVM EMPTY = new ReservationFormVM(FieldConstraints.of(Reservation.class));
}
