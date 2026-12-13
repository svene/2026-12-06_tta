package org.acme.shop.feature.frontenddemo;

import org.acme.shop.cross.htmlrender.app.UiEventName;
import org.acme.shop.cross.htmlrender.infra.HtmxHeaders;
import org.acme.shop.cross.problem.ProblemDetail;
import org.acme.shop.cross.problem.ProblemResponse;
import org.acme.shop.cross.problem.ProblemType;
import org.acme.shop.cross.validation.FieldViolation;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Frontend demo page's mutations: each shows one way a form's errors reach the browser. {@code submitEntry} answers
 * 204 plus an HX-Trigger event on success; a 400 problem details of type {@code invalid-input} for a violated Field
 * constraint or the rule across fields ("to after from", checked on the server only); a 409 of type
 * {@code name-taken} when the Handler's Business rule refuses the name. Both problems name their field in
 * {@code errors}, so the form-problems extension shows them there. {@code fail} lets the Handler throw: the global
 * mapper answers 500 and the page shows its error banner.
 */
@Path("/frontend-demo")
public class FrontendDemoActionReceiver {

	private static final Logger LOG = Logger.getLogger(FrontendDemoActionReceiver.class);

	@Inject
	FrontendDemoHandler frontendDemoHandler;

	@POST
	@Path("/submit")
	@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
	// No @Produces: the browser's Accept (htmx sends text/html) reaches this method unchanged through the Front
	// server, and the answer is a 204 or problem details whose media type ProblemResponse sets itself.
	public Response submitEntry(@FormParam("name") String name, @FormParam("quantity") String quantity,
	                       @FormParam("from") String from, @FormParam("to") String to) {
		LOG.infof("FRONTEND_DEMO_FORM_RECEIVED name=%s quantity=%s from=%s to=%s", name, quantity, from, to);
		List<FieldViolation> violations = validate(name, quantity, from, to);
		if (!violations.isEmpty()) {
			return ProblemResponse.invalidInput(LOG, "FRONTEND_DEMO_FORM_INVALID", violations);
		}
		FrontendDemoEntry entry = new FrontendDemoEntry(name, Integer.parseInt(quantity.strip()),
			LocalDate.parse(from.strip()), LocalDate.parse(to.strip()));
		return answer(frontendDemoHandler.submit(entry));
	}

	@POST
	@Path("/fail")
	// No @Produces, as above: the global mapper answers the Handler's exception with a 500.
	public Response fail() {
		LOG.info("FRONTEND_DEMO_FAIL_RECEIVED");
		frontendDemoHandler.fail();
		return Response.noContent().build();
	}

	/** The Handler's outcome as an answer: 204 plus the event, or the Business rule's 409 at the name field. */
	static Response answer(FrontendDemoOutcome outcome) {
		return switch (outcome) {
			case FrontendDemoOutcome.Submitted submitted -> Response.noContent()
				.header(HtmxHeaders.HX_TRIGGER, UiEventName.FrontendDemoSubmitted.name())
				.build();
			case FrontendDemoOutcome.NameTaken taken -> ProblemResponse.of(LOG, "FRONTEND_DEMO_NAME_TAKEN",
				ProblemType.NAME_TAKEN, Map.of("errors", List.of(new ProblemDetail.Error("is already taken", "#/name"))));
		};
	}

	/**
	 * A demo check on plain Strings; empty means valid. First the text (present, a number, an ISO date such as
	 * {@code 2026-12-24}, what a date input sends), then, only if the text is valid, the typed rules: the quantity's
	 * range and the rule across fields, "to after from", reported at {@code to}. The validation Technique replaces it
	 * with FrontendDemoEntry.parse(), whose constraints say the same.
	 */
	static List<FieldViolation> validate(String name, String quantity, String from, String to) {
		List<FieldViolation> violations = new ArrayList<>();
		if (name == null || name.isBlank()) {
			violations.add(violation("name", "must not be blank"));
		} else if (name.length() > 20) {
			violations.add(violation("name", "size must be between 0 and 20"));
		}
		String quantityText = quantity == null ? "" : quantity.strip();
		if (quantityText.isEmpty()) {
			violations.add(violation("quantity", "must not be blank"));
		} else if (!quantityText.matches("[+-]?\\d{1,9}")) {
			violations.add(violation("quantity", "must be a number"));
		}
		LocalDate fromDate = date("from", from, violations);
		LocalDate toDate = date("to", to, violations);
		if (!violations.isEmpty()) {
			return violations;
		}
		int amount = Integer.parseInt(quantityText);
		if (amount < 1) {
			violations.add(violation("quantity", "must be greater than or equal to 1"));
		} else if (amount > 10) {
			violations.add(violation("quantity", "must be less than or equal to 10"));
		}
		if (!toDate.isAfter(fromDate)) {
			violations.add(violation("to", "must be after from"));
		}
		return violations;
	}

	private static LocalDate date(String field, String value, List<FieldViolation> violations) {
		if (value == null || value.isBlank()) {
			violations.add(violation(field, "must not be blank"));
			return null;
		}
		try {
			return LocalDate.parse(value.strip());
		} catch (DateTimeParseException e) {
			violations.add(violation(field, "must be a date"));
			return null;
		}
	}

	private static FieldViolation violation(String field, String message) {
		return new FieldViolation(List.of(field), message);
	}
}
