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

import java.util.ArrayList;
import java.util.List;

/**
 * Inbound adapter of the reservation slice: translates HTTP requests into calls on {@link ReservationHandler}.
 * Invalid input is a 400 with problem details of the type {@code invalid-input}, built by {@link ProblemResponse}.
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
        List<FieldViolation> violations = validate(request);
        if (!violations.isEmpty()) {
            return ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", violations);
        }
        int persons = Integer.parseInt(request.persons().strip());
        return Response.status(Response.Status.CREATED)
            .entity(new AcceptedJson(reservationHandler.accept(new Reservation(request.name(), persons))))
            .build();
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

    /**
     * A demo check on plain Strings; empty means valid. The validation Technique replaces it with Reservation.parse();
     * a real feature parses its input into a domain value the same way.
     */
    static List<FieldViolation> validate(ReservationJson request) {
        if (request == null) {
            return List.of(new FieldViolation(List.of(), "must not be empty"));
        }
        List<FieldViolation> violations = new ArrayList<>();
        if (request.name() == null || request.name().isBlank()) {
            violations.add(new FieldViolation(List.of("name"), "must not be blank"));
        }
        String persons = request.persons() == null ? "" : request.persons().strip();
        if (persons.isEmpty()) {
            violations.add(new FieldViolation(List.of("persons"), "must not be blank"));
        } else if (!persons.matches("[+-]?\\d{1,9}")) {
            violations.add(new FieldViolation(List.of("persons"), "must be a number"));
        } else if (Integer.parseInt(persons) <= 0) {
            violations.add(new FieldViolation(List.of("persons"), "must be greater than 0"));
        }
        return violations;
    }
}
