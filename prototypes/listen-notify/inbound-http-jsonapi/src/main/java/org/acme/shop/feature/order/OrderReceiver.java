package org.acme.shop.feature.order;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Inbound adapter of the order slice: translates HTTP requests into calls on {@link OrderHandler}. Invalid input is a
 * 400 with problem details of the type {@code invalid-input}, built by {@link ProblemResponse}; a table nobody sits at
 * is a 409 {@code table-not-occupied}, an unknown table a 404.
 */
@RunOnVirtualThread
@Path("/api")
public class OrderReceiver {

    private static final Logger LOG = Logger.getLogger(OrderReceiver.class);

    @Inject
    OrderHandler orderHandler;

    @POST
    @Path("/tables/{number}/orders")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response place(@PathParam("number") Integer number, OrderRequest request) {
        LOG.infof("ORDER_RECEIVED table=%d %s", number, request);
        List<FieldViolation> violations = validate(request);
        if (!violations.isEmpty()) {
            return ProblemResponse.invalidInput(LOG, "ORDER_INVALID", violations);
        }
        int quantity = Integer.parseInt(request.quantity().strip());
        return placed(orderHandler.place(number, new Order(request.item(), quantity)));
    }

    @GET
    @Path("/orders")
    @Produces(MediaType.APPLICATION_JSON)
    public Response orders() {
        return Response.ok(orderHandler.orders().stream().map(PlacedOrderJson::of).toList()).build();
    }

    private static Response placed(PlacedOrder order) {
        return Response.status(Response.Status.CREATED).entity(PlacedOrderJson.of(order)).build();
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
     * A demo check on plain Strings; empty means valid. The validation Technique replaces it with Order.parse();
     * a real feature parses its input into a domain value the same way.
     */
    static List<FieldViolation> validate(OrderRequest request) {
        if (request == null) {
            return List.of(new FieldViolation(List.of(), "must not be empty"));
        }
        List<FieldViolation> violations = new ArrayList<>();
        if (request.item() == null || request.item().isBlank()) {
            violations.add(new FieldViolation(List.of("item"), "must not be blank"));
        }
        String quantity = request.quantity() == null ? "" : request.quantity().strip();
        if (quantity.isEmpty()) {
            violations.add(new FieldViolation(List.of("quantity"), "must not be blank"));
        } else if (!quantity.matches("[+-]?\\d{1,9}")) {
            violations.add(new FieldViolation(List.of("quantity"), "must be a number"));
        } else if (Integer.parseInt(quantity) <= 0) {
            violations.add(new FieldViolation(List.of("quantity"), "must be greater than 0"));
        }
        return violations;
    }
}
