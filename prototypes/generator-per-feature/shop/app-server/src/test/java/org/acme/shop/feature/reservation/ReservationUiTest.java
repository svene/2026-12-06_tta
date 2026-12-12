package org.acme.shop.feature.reservation;

import org.acme.shop.cross.contract.InvalidInput;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

/**
 * The reservation slice as the htmx UI sees it: the {route, vm} envelopes the Hono templates in the browser receive, the
 * Field constraints of the ReservationForm, and the answers of ReservationActionReceiver: 204 plus an event, or problem details
 * of type invalid-input that the form-problems extension shows on the fields.
 * <p>
 * Layer 4 of the Contract test: every exchange is validated against inbound-http-json-vm.yaml, the Envelope's
 * {@code route} const and the HX-Trigger enum included. A test that sends what the spec forbids on purpose (an unknown
 * route, a non-numeric or too small {@code persons}) is an {@link InvalidInput} test.
 */
@QuarkusTest
class ReservationUiTest {

	private static final String INVALID_INPUT = "https://example.org/problems/invalid-input";

	@Test
	void pageIsAnEnvelope() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/ReservationPage")
			.then().statusCode(200)
			.body("route", equalTo("ReservationPage"))
			.body("vm.form.constraints.name", equalTo(Map.of("required", "")));
	}

	@Test
	void formRouteAnswersTheFieldConstraints() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/ReservationForm")
			.then().statusCode(200)
			.body("route", equalTo("ReservationForm"))
			.body("vm.constraints.name", equalTo(Map.of("required", "")))
			.body("vm.constraints.persons", equalTo(Map.of("type", "number", "inputmode", "numeric", "step", "1", "min", "1")));
	}

	@Test
	@InvalidInput
	void unknownRouteIs404() {
		given().when().get("/uiroute/NoSuchRoute").then().statusCode(404);
	}

	@Test
	@InvalidInput
	void invalidInputIs400ProblemDetailsWithAPointerAndDetailPerField() {
		given().contentType(ContentType.URLENC).formParam("name", " ").formParam("persons", "x")
			.when().post("/reservations")
			.then().statusCode(400)
			.contentType("application/problem+json")
			.body("type", equalTo(INVALID_INPUT))
			.body("status", equalTo(400))
			.body("errors.pointer", contains("#/name", "#/persons"))
			.body("errors.detail", contains("must not be blank", "must be a number"));
	}

	@Test
	@InvalidInput
	void aNonNumericPersonsIsReported() {
		assertOnlyViolation("guest", "x", "persons", "must be a number");
	}

	@Test
	@InvalidInput
	void aBlankNameIsReported() {
		assertOnlyViolation("   ", "2", "name", "must not be blank");
	}

	@Test
	@InvalidInput
	void aPersonsBelowTheLimitIsReported() {
		assertOnlyViolation("guest", "0", "persons", "must be greater than 0");
	}

	@Test
	void acceptingIs204WithTheEventAndTheListShowsIt() {
		given().contentType(ContentType.URLENC).formParam("name", "Ada").formParam("persons", "3")
			.when().post("/reservations")
			.then().statusCode(204)
			.header("HX-Trigger", "ReservationAccepted");
		given().when().get("/uiroute/ReservationList")
			.then().statusCode(200)
			.body("vm.items.name", hasItem("Ada"))
			.body("vm.items.persons", hasItem(3));
	}

	@Test
	@InvalidInput
	void theReceiptIsLoggedWithTheRawInputAlsoWhenInvalid() {
		List<String> messages = new CopyOnWriteArrayList<>();
		Handler handler = new Handler() {
			@Override
			public void publish(LogRecord record) {
				messages.add(record instanceof ExtLogRecord ext ? ext.getFormattedMessage() : record.getMessage());
			}

			@Override
			public void flush() {}

			@Override
			public void close() {}
		};
		Logger logger = Logger.getLogger(ReservationActionReceiver.class.getName());
		logger.addHandler(handler);
		try {
			given().contentType(ContentType.URLENC).formParam("name", "raw-guest").formParam("persons", " x ")
				.when().post("/reservations")
				.then().statusCode(400);
		} finally {
			logger.removeHandler(handler);
		}
		assertThat(messages).contains("RESERVATION_FORM_RECEIVED name=raw-guest persons= x ");
		assertThat(messages).anyMatch(message -> message.startsWith("RESERVATION_FORM_INVALID "));
	}

	private static void assertOnlyViolation(String name, String persons, String field, String detail) {
		given().contentType(ContentType.URLENC).formParam("name", name).formParam("persons", persons)
			.when().post("/reservations")
			.then().statusCode(400)
			.contentType("application/problem+json")
			.body("type", equalTo(INVALID_INPUT))
			.body("errors.pointer", contains("#/" + field))
			.body("errors.detail", contains(detail));
	}
}
