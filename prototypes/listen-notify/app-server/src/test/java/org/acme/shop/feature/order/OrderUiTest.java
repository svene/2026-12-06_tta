package org.acme.shop.feature.order;

import org.acme.shop.feature.reservation.Booking;
import org.acme.shop.feature.reservation.BookingStatus;
import org.acme.shop.feature.reservation.Reservation;
import org.acme.shop.feature.reservation.ReservationHandler;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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

/**
 * The order slice as the htmx UI sees it: the {route, vm} envelopes the Hono templates in the browser receive, the
 * Field constraints of a table's OrderForm, the order lines of a table and of the kitchen, and the answers of
 * OrderActionReceiver: 204 plus an event, problem details of type invalid-input that the form-problems extension shows
 * on the fields, or table-not-occupied. Guests are seated through ReservationHandler, without waiting for its delay;
 * the tables are shared by every test, so each test's guests leave afterwards.
 */
@QuarkusTest
class OrderUiTest {

	private static final String INVALID_INPUT = "https://example.org/problems/invalid-input";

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
	void tableOrdersIsAnEnvelope() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/TableOrders?id=1")
			.then().statusCode(200)
			.body("route", equalTo("TableOrders"))
			.body("vm.table", equalTo(1))
			.body("vm.form.table", equalTo(1))
			.body("vm.form.constraints.item", equalTo(Map.of("required", "")))
			.body("vm.list.table", equalTo(1));
	}

	@Test
	void formRouteAnswersTheTableAndTheFieldConstraints() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/OrderForm?id=2")
			.then().statusCode(200)
			.body("route", equalTo("OrderForm"))
			.body("vm.table", equalTo(2))
			.body("vm.constraints.item", equalTo(Map.of("required", "")))
			.body("vm.constraints.quantity", equalTo(Map.of("type", "number", "inputmode", "numeric", "step", "1", "min", "1")));
	}

	@Test
	void kitchenPageIsAnEnvelope() {
		given().accept(ContentType.JSON)
			.when().get("/uiroute/KitchenPage")
			.then().statusCode(200)
			.body("route", equalTo("KitchenPage"))
			.body("vm.orders", hasKey("items"));
	}

	@Test
	void anUnknownTableIs404ForEveryTableRoute() {
		for (String route : List.of("TableOrders", "OrderForm", "TableOrderList")) {
			given().accept(ContentType.JSON)
				.when().get("/uiroute/" + route + "?id=9")
				.then().statusCode(404)
				.contentType("application/problem+json")
				.body("type", equalTo("about:blank"));
		}
	}

	@Test
	void invalidInputIs400ProblemDetailsWithAPointerAndDetailPerField() {
		given().contentType(ContentType.URLENC).formParam("item", " ").formParam("quantity", "x")
			.when().post("/tables/1/orders")
			.then().statusCode(400)
			.contentType("application/problem+json")
			.body("type", equalTo(INVALID_INPUT))
			.body("status", equalTo(400))
			.body("errors.pointer", contains("#/item", "#/quantity"))
			.body("errors.detail", contains("must not be blank", "must be a number"));
	}

	@Test
	void aNonNumericQuantityIsReported() {
		assertOnlyViolation("soup", "x", "quantity", "must be a number");
	}

	@Test
	void aBlankItemIsReported() {
		assertOnlyViolation("   ", "2", "item", "must not be blank");
	}

	@Test
	void aQuantityBelowTheLimitIsReported() {
		assertOnlyViolation("soup", "0", "quantity", "must be greater than 0");
	}

	@Test
	void placingIs204WithTheEventAndTheTableAndTheKitchenShowIt() {
		int table = seat("Miller", 3);
		given().contentType(ContentType.URLENC).formParam("item", "ui-pasta").formParam("quantity", "2")
			.when().post("/tables/" + table + "/orders")
			.then().statusCode(204)
			.header("HX-Trigger", "OrderPlaced");
		await().atMost(30, SECONDS).untilAsserted(() -> {
			given().when().get("/uiroute/TableOrderList?id=" + table)
				.then().statusCode(200)
				.body("route", equalTo("TableOrderList"))
				.body("vm.table", equalTo(table))
				.body("vm.items.item", contains("ui-pasta"))
				.body("vm.items.quantity", contains(2))
				.body("vm.items.status", contains("in_kitchen"));
			given().when().get("/uiroute/KitchenOrders")
				.then().statusCode(200)
				.body("route", equalTo("KitchenOrders"))
				.body("vm.items.findAll { it.item == 'ui-pasta' }.table", contains(table))
				.body("vm.items.findAll { it.item == 'ui-pasta' }.status", contains("in_kitchen"));
		});
	}

	@Test
	void placingAtAFreeTableIs409() {
		given().contentType(ContentType.URLENC).formParam("item", "soup").formParam("quantity", "1")
			.when().post("/tables/5/orders")
			.then().statusCode(409)
			.contentType("application/problem+json")
			.body("type", equalTo("https://example.org/problems/table-not-occupied"))
			.body("status", equalTo(409))
			.body("table", equalTo(5));
	}

	@Test
	void placingAtAnUnknownTableIs404() {
		given().contentType(ContentType.URLENC).formParam("item", "soup").formParam("quantity", "1")
			.when().post("/tables/9/orders")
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
		Logger logger = Logger.getLogger(OrderActionReceiver.class.getName());
		logger.addHandler(handler);
		try {
			given().contentType(ContentType.URLENC).formParam("item", "raw-soup").formParam("quantity", " x ")
				.when().post("/tables/1/orders")
				.then().statusCode(400);
		} finally {
			logger.removeHandler(handler);
		}
		assertThat(messages).contains("ORDER_FORM_RECEIVED table=1 item=raw-soup quantity= x ");
		assertThat(messages).anyMatch(message -> message.startsWith("ORDER_FORM_INVALID "));
	}

	/** Seats the guests at once, without waiting for the delay, and answers their table. */
	private int seat(String name, int persons) {
		Booking booking = reservationHandler.decide(reservationHandler.request(new Reservation(name, persons)).id());
		assertThat(booking.status()).isEqualTo(BookingStatus.CONFIRMED);
		return booking.table();
	}

	private static void assertOnlyViolation(String item, String quantity, String field, String detail) {
		given().contentType(ContentType.URLENC).formParam("item", item).formParam("quantity", quantity)
			.when().post("/tables/1/orders")
			.then().statusCode(400)
			.contentType("application/problem+json")
			.body("type", equalTo(INVALID_INPUT))
			.body("errors.pointer", contains("#/" + field))
			.body("errors.detail", contains(detail));
	}
}
