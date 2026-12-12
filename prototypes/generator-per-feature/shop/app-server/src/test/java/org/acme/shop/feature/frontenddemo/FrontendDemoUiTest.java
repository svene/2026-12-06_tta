package org.acme.shop.feature.frontenddemo;

import org.acme.shop.cross.contract.InvalidInput;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/**
 * The Frontend demo slice as the htmx UI sees it: the {route, vm} envelopes, the Field constraints of the
 * FrontendDemoForm, and the answers of FrontendDemoActionReceiver: 204 plus an event; a 400 of type invalid-input per
 * violated field, the rule across fields ("to after from") included; a 409 of type name-taken at the name; and the
 * Fail button's 500 from the global mapper.
 * <p>
 * Layer 4 of the Contract test: every exchange is validated against inbound-http-json-vm.yaml. A test that sends what
 * the spec forbids on purpose (a blank or too long name, a quantity that is no number or out of range, a text that is
 * no date) is an {@link InvalidInput} test; "to after from" is not in the spec, so its 400 is an ordinary exchange.
 */
@QuarkusTest
class FrontendDemoUiTest {

	private static final String INVALID_INPUT = "https://example.org/problems/invalid-input";
	private static final String NAME_TAKEN = "https://example.org/problems/name-taken";

	@Test
	void pageIsAnEnvelope() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/FrontendDemoPage")
			.then().statusCode(200)
			.body("route", equalTo("FrontendDemoPage"))
			.body("vm.form.constraints.name", equalTo(Map.of("required", "", "maxlength", "20")));
	}

	@Test
	void formRouteAnswersTheFieldConstraints() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/FrontendDemoForm")
			.then().statusCode(200)
			.body("route", equalTo("FrontendDemoForm"))
			.body("vm.constraints.name", equalTo(Map.of("required", "", "maxlength", "20")))
			.body("vm.constraints.quantity",
				equalTo(Map.of("type", "number", "inputmode", "numeric", "step", "1", "min", "1", "max", "10")))
			.body("vm.constraints.from", equalTo(Map.of("type", "date", "required", "")))
			.body("vm.constraints.to", equalTo(Map.of("type", "date", "required", "")));
	}

	@Test
	void noticeRouteAnswersTheText() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/FrontendDemoNotice")
			.then().statusCode(200)
			.body("route", equalTo("FrontendDemoNotice"))
			.body("vm.text", equalTo("Submitted. Nothing was stored."));
	}

	@Test
	void submittingIs204WithTheEvent() {
		submit("Ada", "3", "2026-12-24", "2026-12-26")
			.then().statusCode(204)
			.header("HX-Trigger", "FrontendDemoSubmitted");
	}

	@Test
	@InvalidInput
	void everyFieldIsReportedAtItsPointer() {
		submit(" ", "x", "24.12.2026", "")
			.then().statusCode(400)
			.contentType("application/problem+json")
			.body("type", equalTo(INVALID_INPUT))
			.body("status", equalTo(400))
			.body("errors.pointer", contains("#/from", "#/name", "#/quantity", "#/to"))
			.body("errors.detail", contains("must be a date", "must not be blank", "must be a number", "must not be blank"));
	}

	@Test
	@InvalidInput
	void aTooLongNameIsReported() {
		assertOnlyViolation(submit("a".repeat(21), "3", "2026-12-24", "2026-12-26"), "name", "size must be between 0 and 20");
	}

	@Test
	@InvalidInput
	void aQuantityBelowTheRangeIsReported() {
		assertOnlyViolation(submit("Ada", "0", "2026-12-24", "2026-12-26"), "quantity", "must be greater than or equal to 1");
	}

	@Test
	@InvalidInput
	void aQuantityAboveTheRangeIsReported() {
		assertOnlyViolation(submit("Ada", "11", "2026-12-24", "2026-12-26"), "quantity", "must be less than or equal to 10");
	}

	@Test
	void toNotAfterFromIsReportedAtTo() {
		assertOnlyViolation(submit("Ada", "3", "2026-12-24", "2026-12-24"), "to", "must be after from");
	}

	@Test
	void aTakenNameIs409AtTheName() {
		submit("taken", "3", "2026-12-24", "2026-12-26")
			.then().statusCode(409)
			.contentType("application/problem+json")
			.body("type", equalTo(NAME_TAKEN))
			.body("status", equalTo(409))
			.body("errors.pointer", contains("#/name"))
			.body("errors.detail", contains("is already taken"));
	}

	@Test
	void failIs500ProblemDetailsFromTheGlobalMapper() {
		// The Accept htmx sends for an Action (hx-hono.ts).
		given().accept("application/json, application/problem+json, text/html;q=0.9")
			.when().post("/frontend-demo/fail")
			.then().statusCode(500)
			.contentType("application/problem+json")
			.body("type", equalTo("about:blank"))
			.body("status", equalTo(500));
	}

	private static io.restassured.response.Response submit(String name, String quantity, String from, String to) {
		return given().contentType(ContentType.URLENC)
			.formParam("name", name).formParam("quantity", quantity).formParam("from", from).formParam("to", to)
			.when().post("/frontend-demo/submit");
	}

	private static void assertOnlyViolation(io.restassured.response.Response response, String field, String detail) {
		response.then().statusCode(400)
			.contentType("application/problem+json")
			.body("type", equalTo(INVALID_INPUT))
			.body("errors.pointer", contains("#/" + field))
			.body("errors.detail", contains(detail));
	}
}
