package org.acme.shop.feature.reservation;

import org.acme.shop.cross.htmlrender.app.UiEventName;
import org.acme.shop.cross.htmlrender.infra.HtmxHeaders;
import org.acme.shop.cross.htmlrender.infra.UiEventsSSE;
import io.github.svene.tta.http.ProblemResponse;
import org.acme.shop.cross.problem.ActionProblem;
import org.acme.shop.cross.table.TableNotOccupied;
import org.acme.shop.cross.table.UnknownTable;
import io.github.svene.tta.validation.FieldViolation;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The reservation slice's mutations, for the htmx UI: the same use cases as ReservationReceiver (JSON, for other clients),
 * here fed by a form. A success is 204 plus an HX-Trigger event the affected components re-fetch on. Invalid input is
 * a 400 with problem details of the type {@code invalid-input} from {@link ProblemResponse}; the browser's
 * form-problems extension shows each violation on its field, and nothing is swapped. A request is only pending at
 * first: the restaurant decides it later and ReservationEventReceiver pushes that, so a declined request is state the
 * row shows, not an error. A table nobody sits at breaks a Business rule, a 409 {@code table-not-occupied}; an unknown
 * table is a 404.
 */
@RunOnVirtualThread
@Path("/")
public class ReservationActionReceiver {

	private static final Logger LOG = Logger.getLogger(ReservationActionReceiver.class);

	@Inject
	ReservationHandler reservationHandler;

	@Inject
	UiEventsSSE uiEventsSSE;

	@POST
	@Path("reservations")
	@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
	@Produces(MediaType.APPLICATION_JSON)
	public Response request(@FormParam("name") String name, @FormParam("persons") String persons) {
		LOG.infof("RESERVATION_FORM_RECEIVED name=%s persons=%s", name, persons);
		List<FieldViolation> violations = validate(name, persons);
		if (!violations.isEmpty()) {
			return ProblemResponse.invalidInput(LOG, "RESERVATION_FORM_INVALID", violations);
		}
		Booking booking = reservationHandler.request(new Reservation(name, Integer.parseInt(persons.strip())));
		// The header reaches the page that asked, the push every other open page.
		uiEventsSSE.broadcast(UiEventName.ReservationAccepted.name(), String.valueOf(booking.id()));
		return Response.noContent()
			.header(HtmxHeaders.HX_TRIGGER, UiEventName.ReservationAccepted.name())
			.build();
	}

	@POST
	@Path("tables/{number}/leave")
	@Produces(MediaType.APPLICATION_JSON)
	public Response leave(@PathParam("number") int number) {
		LOG.infof("GUESTS_LEAVE_RECEIVED table=%d", number);
		reservationHandler.leave(number);
		// The header reaches the page that asked, the push every other open page.
		uiEventsSSE.broadcast(UiEventName.GuestsLeft.name());
		return Response.noContent()
			.header(HtmxHeaders.HX_TRIGGER, UiEventName.GuestsLeft.name())
			.build();
	}

	@ServerExceptionMapper
	public Response mapTableNotOccupied(TableNotOccupied e) {
		return ProblemResponse.of(LOG, "TABLE_NOT_OCCUPIED", ActionProblem.TABLE_NOT_OCCUPIED, Map.of("table", e.number()));
	}

	@ServerExceptionMapper
	public Response mapUnknownTable(UnknownTable e) {
		LOG.infof("TABLE_UNKNOWN table=%d", e.number());
		return ProblemResponse.aboutBlank(Response.Status.NOT_FOUND);
	}

	/**
	 * A demo check on plain Strings, the same rules as ReservationReceiver.validate; empty means valid. The validation
	 * Technique replaces it with Reservation.parse(); a real feature's form parses its input into a domain value the same way.
	 */
	static List<FieldViolation> validate(String name, String persons) {
		List<FieldViolation> violations = new ArrayList<>();
		if (name == null || name.isBlank()) {
			violations.add(new FieldViolation(List.of("name"), "must not be blank"));
		}
		String text = persons == null ? "" : persons.strip();
		if (text.isEmpty()) {
			violations.add(new FieldViolation(List.of("persons"), "must not be blank"));
		} else if (!text.matches("[+-]?\\d{1,9}")) {
			violations.add(new FieldViolation(List.of("persons"), "must be a number"));
		} else if (Integer.parseInt(text) <= 0) {
			violations.add(new FieldViolation(List.of("persons"), "must be greater than 0"));
		}
		return violations;
	}
}
