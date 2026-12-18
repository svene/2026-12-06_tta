package org.acme.shop.feature.reservation;

import org.acme.shop.cross.jsonapi.JsonInputErrors;
import org.acme.shop.cross.problem.ProblemResponse;
import org.acme.shop.cross.problem.ProblemType;
import org.acme.shop.cross.table.TableNotOccupied;
import org.acme.shop.cross.table.UnknownTable;
import org.acme.shop.cross.validation.FieldViolation;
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
import java.util.List;
import java.util.Map;

/**
 * Inbound adapter of the reservation slice: translates HTTP requests into calls on {@link ReservationHandler}.
 * A request is answered at once with a pending booking (202); it is decided later, so the client reads it again.
 * Untrusted input becomes a {@link Reservation} only through {@link ParsedReservation#parse}; a violation is a 400 with
 * problem details of the type {@code invalid-input}, built by {@link ProblemResponse}, never an exception. No
 * {@code @Valid} here: the domain value owns its constraints. A table nobody sits at is a 409
 * {@code table-not-occupied}, an unknown table a 404.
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
        if (request == null) {
            return ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", List.of(new FieldViolation(List.of(), "must not be empty")));
        }
        return switch (ParsedReservation.parse(request.name(), request.persons())) {
            case Reservation reservation -> pending(reservationHandler.request(reservation));
            case ParsedReservation.Invalid invalid -> ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", FieldViolation.of(invalid.violations()));
        };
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
        return ProblemResponse.of(LOG, "TABLE_NOT_OCCUPIED", ProblemType.TABLE_NOT_OCCUPIED, Map.of("table", e.number()));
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
}
