package org.acme.shop.feature.reservation;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static io.restassured.RestAssured.given;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/**
 * The reservation slice as the htmx UI sees it: the {route, vm} envelopes the Hono templates in the browser receive, the
 * Field constraints of the ReservationForm, the pending requests, the occupied tables and the Tables page,
 * and the answers of ReservationActionReceiver: 204 plus an event, problem details of type invalid-input that the
 * form-problems extension shows on the fields, or table-not-occupied. A request is decided after
 * {@code restaurant.confirm-delay} (200 ms in tests), so the tests wait for it; the tables are shared by every test,
 * so each test's guests leave afterwards.
 */
@QuarkusTest
class ReservationUiTest {

	private static final String INVALID_INPUT = "https://example.org/problems/invalid-input";
	private static final String ISO_INSTANT = "\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(\\.\\d+)?Z";

	@Inject
	ReservationHandler reservationHandler;

	@AfterEach
	void everyoneLeaves() {
		await().atMost(10, SECONDS).until(() -> reservationHandler.bookings().stream()
			.noneMatch(booking -> booking.status() == BookingStatus.PENDING));
		reservationHandler.bookings().stream()
			.filter(booking -> booking.status() == BookingStatus.CONFIRMED)
			.forEach(booking -> reservationHandler.leave(booking.table()));
	}

	@Test
	void restaurantPageIsAnEnvelope() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/RestaurantPage")
			.then().statusCode(200)
			.body("route", equalTo("RestaurantPage"))
			.body("vm.form.constraints.name", equalTo(Map.of("required", "")))
			.body("vm.pending", hasKey("items"))
			.body("vm.occupied", hasKey("items"));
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
	void unknownRouteIs404() {
		given().when().get("/uiroute/NoSuchRoute").then().statusCode(404);
	}

	@Test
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
	void aNonNumericPersonsIsReported() {
		assertOnlyViolation("guest", "x", "persons", "must be a number");
	}

	@Test
	void aBlankNameIsReported() {
		assertOnlyViolation("   ", "2", "name", "must not be blank");
	}

	@Test
	void aPersonsBelowTheLimitIsReported() {
		assertOnlyViolation("guest", "0", "persons", "must be greater than 0");
	}

	@Test
	void requestingIs204WithTheEventAndTheRequestIsDecided() {
		given().contentType(ContentType.URLENC).formParam("name", "Ada").formParam("persons", "3")
			.when().post("/reservations")
			.then().statusCode(204)
			.header("HX-Trigger", "ReservationAccepted");
		long id = idOf("Ada");
		await().atMost(10, SECONDS).untilAsserted(() -> given().when().get("/uiroute/PendingBooking?id=" + id)
			.then().statusCode(200)
			.body("route", equalTo("PendingBooking"))
			.body("vm.id", equalTo((int) id))
			.body("vm.state", equalTo("confirmed"))
			.body("vm.name", equalTo("Ada"))
			.body("vm.persons", equalTo(3))
			.body("vm.table", notNullValue()));
		given().when().get("/uiroute/PendingBookings")
			.then().statusCode(200)
			.body("route", equalTo("PendingBookings"))
			.body("vm.items.id", not(hasItem((int) id)));
	}

	@Test
	void aRequestNoTableFitsIsDeclinedAsState() {
		long id = reservationHandler.request(new Reservation("crowd", 7)).id();
		await().atMost(10, SECONDS).untilAsserted(() -> given().when().get("/uiroute/PendingBooking?id=" + id)
			.then().statusCode(200)
			.body("vm.state", equalTo("declined"))
			.body("vm.persons", equalTo(7))
			.body("vm.table", nullValue()));
	}

	@Test
	void aWaitingRequestCarriesTheGuestsAndHowLongTheyWait() {
		Instant requestedAt = Instant.parse("2026-12-24T18:00:00Z");
		Booking booking = new Booking(1, "Smith", 2, BookingStatus.PENDING, null, requestedAt, null, null);
		assertThat(PendingBookingVM.of(booking, requestedAt.plusSeconds(3)))
			.isEqualTo(new PendingBookingVM(1, "waiting", "Smith", 2, 3, null));
	}

	@Test
	void anUnknownPendingBookingIs404() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/PendingBooking?id=999999")
			.then().statusCode(404)
			.contentType("application/problem+json")
			.body("type", equalTo("about:blank"));
	}

	@Test
	void occupiedTablesShowTheGuests() {
		int table = seat("Miller", 3);
		given().when().get("/uiroute/OccupiedTables")
			.then().statusCode(200)
			.body("route", equalTo("OccupiedTables"))
			.body("vm.items.number", hasItem(table))
			.body("vm.items.find { it.number == " + table + " }.seats", equalTo(4))
			.body("vm.items.find { it.number == " + table + " }.name", equalTo("Miller"))
			.body("vm.items.find { it.number == " + table + " }.persons", equalTo(3));
	}

	@Test
	void tablesPageShowsEveryTableAndTheHistory() {
		int table = seat("Lovelace", 1);
		given().when().get("/uiroute/TablesPage")
			.then().statusCode(200)
			.body("route", equalTo("TablesPage"))
			.body("vm.tables.number", contains(1, 2, 3, 4, 5))
			.body("vm.tables.seats", contains(2, 2, 4, 4, 6))
			.body("vm.tables[4].name", nullValue())
			.body("vm.tables.find { it.number == " + table + " }.name", equalTo("Lovelace"))
			.body("vm.tables.find { it.number == " + table + " }.persons", equalTo(1))
			.body("vm.history.find { it.name == 'Lovelace' }.status", equalTo("confirmed"))
			.body("vm.history.find { it.name == 'Lovelace' }.persons", equalTo(1))
			.body("vm.history.find { it.name == 'Lovelace' }.table", equalTo(table))
			.body("vm.history.find { it.name == 'Lovelace' }.requestedAt", matchesPattern(ISO_INSTANT))
			.body("vm.history.find { it.name == 'Lovelace' }.decidedAt", matchesPattern(ISO_INSTANT))
			.body("vm.history.find { it.name == 'Lovelace' }.endedAt", nullValue());
	}

	@Test
	void guestsLeavingIs204WithTheEventAndFreesTheTable() {
		int table = seat("Hopper", 2);
		given().when().post("/tables/" + table + "/leave")
			.then().statusCode(204)
			.header("HX-Trigger", "GuestsLeft");
		given().when().get("/uiroute/OccupiedTables")
			.then().statusCode(200)
			.body("vm.items.number", not(hasItem(table)));
	}

	@Test
	void leavingAFreeTableIs409() {
		given().when().post("/tables/5/leave")
			.then().statusCode(409)
			.contentType("application/problem+json")
			.body("type", equalTo("https://example.org/problems/table-not-occupied"))
			.body("status", equalTo(409))
			.body("table", equalTo(5));
	}

	@Test
	void leavingAnUnknownTableIs404() {
		given().when().post("/tables/9/leave")
			.then().statusCode(404)
			.contentType("application/problem+json")
			.body("type", equalTo("about:blank"));
	}

	@Test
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

	/** Seats the guests at once, without waiting for the delay, and answers their table. */
	private int seat(String name, int persons) {
		Booking booking = reservationHandler.decide(reservationHandler.request(new Reservation(name, persons)).id());
		assertThat(booking.status()).isEqualTo(BookingStatus.CONFIRMED);
		return booking.table();
	}

	private long idOf(String name) {
		return reservationHandler.bookings().stream()
			.filter(booking -> booking.name().equals(name))
			.reduce((first, second) -> second)
			.orElseThrow()
			.id();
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
