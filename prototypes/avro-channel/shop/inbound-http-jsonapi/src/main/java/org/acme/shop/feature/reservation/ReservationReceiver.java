package org.acme.shop.feature.reservation;

import org.acme.shop.cross.jsonapi.JsonInputErrors;
import org.acme.shop.cross.problem.ProblemResponse;
import org.acme.shop.cross.validation.FieldViolation;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import java.util.List;

/**
 * Inbound adapter of the reservation slice: translates HTTP requests into calls on {@link ReservationHandler}.
 * Untrusted input becomes a {@link Reservation} only through {@link Reservation#parse}; a violation is a 400 with
 * problem details of the type {@code invalid-input}, built by {@link ProblemResponse}, never an exception. No {@code @Valid} here: the domain value owns
 * its constraints.
 */
@Path("/api/reservations")
public class ReservationReceiver {

    private static final Logger LOG = Logger.getLogger(ReservationReceiver.class);

    @Inject
    ReservationHandler reservationHandler;

    /** The Text wire type: every value is text, so a non-number persons value is reported as a violation, not a 400 from Jackson. */
    public record ReservationJson(String name, String persons) {
    }

    public record AcceptedJson(String message) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response accept(ReservationJson request) {
        LOG.infof("RESERVATION_RECEIVED %s", request);
        if (request == null) {
            return ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", List.of(new FieldViolation(List.of(), "must not be empty")));
        }
        return switch (Reservation.parse(request.name(), request.persons())) {
            case Reservation reservation -> Response.status(Response.Status.CREATED)
                .entity(new AcceptedJson(reservationHandler.accept(reservation)))
                .build();
            case ParsedReservation.Invalid invalid -> ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", FieldViolation.of(invalid.violations()));
        };
    }

    // Deserialization errors: the body never reached this class's methods. Not validation. Declared inside the class,
    // so they apply to it only.
    @ServerExceptionMapper
    public Response mapMismatchedInput(MismatchedInputException e) {
        return ProblemResponse.invalidInput(LOG, "JSON_UNREADABLE", JsonInputErrors.of(e));
    }

    @ServerExceptionMapper
    public Response mapWebApplicationException(WebApplicationException e) {
        return JsonInputErrors.of(e)
            .map(violations -> ProblemResponse.invalidInput(LOG, "JSON_UNREADABLE", violations))
            .orElseGet(() -> ProblemResponse.aboutBlank(e.getResponse().getStatusInfo()));
    }
}
