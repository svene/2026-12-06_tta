package org.acme.shop.feature.reservation;

import org.acme.shop.cross.jsonapi.JsonInputErrors;
import io.github.svene.tta.http.ProblemResponse;
import org.acme.shop.cross.problem.JsonApiProblem;
import org.acme.shop.cross.table.TableNotOccupied;
import org.acme.shop.cross.table.UnknownTable;
import io.github.svene.tta.validation.FieldViolation;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Inbound adapter of the reservation slice: translates HTTP requests into calls on {@link ReservationHandler}.
 * A request is answered at once with a pending booking (202); it is decided later, so the client reads it again.
 * Invalid input is a 400 with problem details of the type {@code invalid-input}, built by {@link ProblemResponse}; a
 * table nobody sits at is a 409 {@code table-not-occupied}, an unknown table a 404.
 */
@RunOnVirtualThread
@Path("/api")
public class ReservationReceiver {

    private static final Logger LOG = Logger.getLogger(ReservationReceiver.class);

    @Inject
    ReservationHandler reservationHandler;

    @POST
    @Path("/reservations")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response request(ReservationRequest request) {
        LOG.infof("RESERVATION_RECEIVED %s", request);
        List<FieldViolation> violations = validate(request);
        if (!violations.isEmpty()) {
            return ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", violations);
        }
        int persons = Integer.parseInt(request.persons().strip());
        return pending(reservationHandler.request(new Reservation(request.name(), persons)));
    }

    @GET
    @Path("/reservations")
    @Produces(MediaType.APPLICATION_JSON)
    public Response bookings() {
        return Response.ok(reservationHandler.bookings().stream().map(BookingJson::of).toList()).build();
    }

    @GET
    @Path("/reservations/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response booking(@PathParam("id") Long id) {
        return reservationHandler.booking(id)
            .map(booking -> Response.ok(BookingJson.of(booking)).build())
            .orElseGet(() -> ProblemResponse.aboutBlank(Response.Status.NOT_FOUND));
    }

    @POST
    @Path("/tables/{number}/leave")
    @Produces(MediaType.APPLICATION_JSON)
    public Response leave(@PathParam("number") Integer number) {
        LOG.infof("LEAVE_RECEIVED table=%d", number);
        return Response.ok(BookingJson.of(reservationHandler.leave(number))).build();
    }

    /** 202: accepted, not decided yet; the Location is where to read the decision. */
    private static Response pending(Booking booking) {
        return Response.accepted(BookingJson.of(booking))
            .location(URI.create("/api/reservations/" + booking.id()))
            .build();
    }

    @ServerExceptionMapper
    public Response mapTableNotOccupied(TableNotOccupied e) {
        return ProblemResponse.of(LOG, "TABLE_NOT_OCCUPIED", JsonApiProblem.TABLE_NOT_OCCUPIED, Map.of("table", e.number()));
    }

    @ServerExceptionMapper
    public Response mapUnknownTable(UnknownTable e) {
        LOG.infof("TABLE_UNKNOWN table=%d", e.number());
        return ProblemResponse.aboutBlank(Response.Status.NOT_FOUND);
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
    static List<FieldViolation> validate(ReservationRequest request) {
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
