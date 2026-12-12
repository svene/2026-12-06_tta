package org.acme.shop.feature.reservation;

import org.acme.shop.cross.htmlrender.app.UiEventName;
import org.acme.shop.cross.htmlrender.infra.HtmxHeaders;
import org.acme.shop.cross.problem.ProblemResponse;
import org.acme.shop.cross.validation.FieldViolation;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;

/**
 * The reservation slice's mutations, for the htmx UI: the same use case as ReservationReceiver (JSON, for other clients),
 * here fed by a form. The form's text becomes a {@link Reservation} only through {@link Reservation#parse(String, String)}.
 * A success is 204 plus an HX-Trigger event the affected components re-fetch on. Invalid input is a 400 problem
 * details of type invalid-input from ProblemResponse, one entry per violated field; nothing is swapped, and the
 * form-problems extension shows each violation on its field. A Business rule would answer a 409 the same way.
 * Path, verb, form fields and the HX-Trigger event come from ReservationActionContract, generated from
 * inbound-http-json-vm.yaml.
 */
public class ReservationActionReceiver implements ReservationActionContract {

	private static final Logger LOG = Logger.getLogger(ReservationActionReceiver.class);

	@Inject
	ReservationHandler reservationHandler;

	@Override
	public Response accept(String name, String persons) {
		LOG.infof("RESERVATION_FORM_RECEIVED name=%s persons=%s", name, persons);
		return switch (Reservation.parse(name, persons)) {
			case Reservation reservation -> {
				reservationHandler.accept(reservation);
				yield Response.noContent()
					.header(HtmxHeaders.HX_TRIGGER, UiEventName.ReservationAccepted.name())
					.build();
			}
			case ParsedReservation.Invalid invalid ->
				ProblemResponse.invalidInput(LOG, "RESERVATION_FORM_INVALID", FieldViolation.of(invalid.violations()));
		};
	}
}
