package org.acme.shop.feature.frontenddemo;

import org.acme.shop.cross.htmlrender.app.UiEventName;
import org.acme.shop.cross.htmlrender.infra.HtmxHeaders;
import org.acme.shop.cross.problem.ProblemDetail;
import org.acme.shop.cross.problem.ProblemResponse;
import org.acme.shop.cross.problem.ProblemType;
import org.acme.shop.cross.validation.FieldViolation;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.Map;

/**
 * The Frontend demo page's mutations: each shows one way a form's errors reach the browser. The form's text becomes
 * a {@link FrontendDemoEntry} only through {@link FrontendDemoEntry#parse(String, String, String, String)}.
 * {@code submitEntry} answers 204 plus an HX-Trigger event on success; a 400 problem details of type
 * {@code invalid-input} for a violated Field constraint or the rule across fields ("to after from", checked on the
 * server only); a 409 of type
 * {@code name-taken} when the Handler's Business rule refuses the name. Both problems name their field in
 * {@code errors}, so the form-problems extension shows them there. {@code fail} lets the Handler throw: the global
 * mapper answers 500 and the page shows its error banner.
 * Paths, verbs, form fields and the HX-Trigger event come from FrontendDemoActionContract, generated from
 * inbound-http-json-vm.yaml.
 */
public class FrontendDemoActionReceiver implements FrontendDemoActionContract {

	private static final Logger LOG = Logger.getLogger(FrontendDemoActionReceiver.class);

	@Inject
	FrontendDemoHandler frontendDemoHandler;

	@Override
	public Response submitEntry(String name, String quantity, String from, String to) {
		LOG.infof("FRONTEND_DEMO_FORM_RECEIVED name=%s quantity=%s from=%s to=%s", name, quantity, from, to);
		return switch (FrontendDemoEntry.parse(name, quantity, from, to)) {
			case FrontendDemoEntry entry -> answer(frontendDemoHandler.submit(entry));
			case ParsedFrontendDemoEntry.Invalid invalid ->
				ProblemResponse.invalidInput(LOG, "FRONTEND_DEMO_FORM_INVALID", FieldViolation.of(invalid.violations()));
		};
	}

	@Override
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
}
