package org.acme.shop.feature.order;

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
 * The order slice's mutation, for the htmx UI: the guests at a table order a meal or a beverage, which OrderHandler
 * sends to the kitchen at once.
 * A success is 204 plus an HX-Trigger event the table's form and the order lists re-fetch on, and the same event
 * pushed to every other open page. The form is checked
 * first: invalid input is a 400 with problem details of the type {@code invalid-input} from {@link ProblemResponse};
 * the browser's form-problems extension shows each violation on its field, and nothing is swapped. A table nobody sits
 * at breaks a Business rule, a 409 {@code table-not-occupied}; an unknown table is a 404.
 */
@RunOnVirtualThread
@Path("/tables/{number}/orders")
public class OrderActionReceiver {

	private static final Logger LOG = Logger.getLogger(OrderActionReceiver.class);

	@Inject
	OrderHandler orderHandler;

	@Inject
	UiEventsSSE uiEventsSSE;

	@POST
	@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
	@Produces(MediaType.APPLICATION_JSON)
	public Response place(@PathParam("number") int number, @FormParam("item") String item, @FormParam("quantity") String quantity) {
		LOG.infof("ORDER_FORM_RECEIVED table=%d item=%s quantity=%s", number, item, quantity);
		List<FieldViolation> violations = validate(item, quantity);
		if (!violations.isEmpty()) {
			return ProblemResponse.invalidInput(LOG, "ORDER_FORM_INVALID", violations);
		}
		PlacedOrder placed = orderHandler.place(number, new Order(item, Integer.parseInt(quantity.strip())));
		// The header reaches the page that asked, the push every other open page.
		uiEventsSSE.broadcast(UiEventName.OrderPlaced.name(), String.valueOf(placed.id()));
		return Response.noContent()
			.header(HtmxHeaders.HX_TRIGGER, UiEventName.OrderPlaced.name())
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
	 * A demo check on plain Strings; empty means valid. The validation Technique replaces it with Order.parse(); a real
	 * feature's form parses its input into a domain value the same way.
	 */
	static List<FieldViolation> validate(String item, String quantity) {
		List<FieldViolation> violations = new ArrayList<>();
		if (item == null || item.isBlank()) {
			violations.add(new FieldViolation(List.of("item"), "must not be blank"));
		}
		String text = quantity == null ? "" : quantity.strip();
		if (text.isEmpty()) {
			violations.add(new FieldViolation(List.of("quantity"), "must not be blank"));
		} else if (!text.matches("[+-]?\\d{1,9}")) {
			violations.add(new FieldViolation(List.of("quantity"), "must be a number"));
		} else if (Integer.parseInt(text) <= 0) {
			violations.add(new FieldViolation(List.of("quantity"), "must be greater than 0"));
		}
		return violations;
	}
}
