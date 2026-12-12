package org.acme.shop.feature.reservation;

import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;

/**
 * The reservation slice's Component routes: each answers its route's Envelope, the view model its template renders.
 * Read only. Paths, verbs and media types come from ReservationUiContract, generated from inbound-http-json-vm.yaml.
 */
public class ReservationUiReceiver implements ReservationUiContract {

	@Inject
	ReservationHandler reservationHandler;

	@Override
	public Response reservationPage() {
		return Response.ok(new ReservationPageEnvelope(new ReservationPageVM(list(), ReservationFormVM.EMPTY))).build();
	}

	@Override
	public Response reservationList() {
		return Response.ok(new ReservationListEnvelope(list())).build();
	}

	@Override
	public Response reservationForm() {
		return Response.ok(new ReservationFormEnvelope(ReservationFormVM.EMPTY)).build();
	}

	private ReservationListVM list() {
		return ReservationListVM.of(reservationHandler.accepted());
	}
}
