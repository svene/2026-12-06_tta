package org.acme.shop.feature.reservation;

/**
 * The answer of the ReservationList route: {@code {"route":"ReservationList","vm":{…}}}. Its schema in
 * inbound-http-json-vm.yaml fixes {@code route} with a {@code const}; the browser picks the template by it.
 */
public record ReservationListEnvelope(String route, ReservationListVM vm) {

	public ReservationListEnvelope(ReservationListVM vm) {
		this("ReservationList", vm);
	}
}
