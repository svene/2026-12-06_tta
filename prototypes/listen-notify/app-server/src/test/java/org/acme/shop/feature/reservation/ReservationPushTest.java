package org.acme.shop.feature.reservation;

import org.acme.shop.cross.htmlrender.UiEventStream;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What every open page hears about a request over the push channel: ReservationAccepted when it is stored, pending, and
 * ReservationConfirmed once the restaurant decided it, also when it declined. Both carry the booking's id.
 */
@QuarkusTest
class ReservationPushTest {

	@TestHTTPResource("/ui-events")
	URI channel;

	@Inject
	ReservationHandler reservationHandler;

	@Test
	void aConfirmedRequestIsPushedTwice() throws Exception {
		Booking decided = requestAndReadBothEvents("push-guest", 2);
		assertThat(decided.status()).isEqualTo(BookingStatus.CONFIRMED);
		reservationHandler.leave(decided.table());
	}

	@Test
	void aDeclinedRequestIsPushedTwiceToo() throws Exception {
		assertThat(requestAndReadBothEvents("push-crowd", 7).status()).isEqualTo(BookingStatus.DECLINED);
	}

	/** Requests a table from the form and answers the booking as it is when ReservationConfirmed arrives. */
	private Booking requestAndReadBothEvents(String name, int persons) throws Exception {
		try (UiEventStream stream = UiEventStream.open(channel)) {
			given().contentType(ContentType.URLENC).formParam("name", name).formParam("persons", persons)
				.when().post("/reservations")
				.then().statusCode(204);
			long id = reservationHandler.bookings().stream()
				.filter(booking -> booking.name().equals(name))
				.findFirst().orElseThrow().id();
			String data = "data: {\"id\":\"" + id + "\"}";
			assertThat(stream.dataOf("ReservationAccepted")).isEqualTo(data);
			String confirmed = stream.dataOf("ReservationConfirmed");
			while (!confirmed.equals(data)) { // another test's request, decided meanwhile
				confirmed = stream.dataOf("ReservationConfirmed");
			}
			return reservationHandler.booking(id).orElseThrow();
		}
	}
}
