package org.acme.shop.feature.reservation;

/**
 * The answer of the ReservationPage route: {@code {"route":"ReservationPage","vm":{…}}}. Its schema in
 * inbound-http-json-vm.yaml fixes {@code route} with a {@code const}; the browser picks the template by it.
 */
public record ReservationPageEnvelope(String route, ReservationPageVM vm) {

	public ReservationPageEnvelope(ReservationPageVM vm) {
		this("ReservationPage", vm);
	}
}
