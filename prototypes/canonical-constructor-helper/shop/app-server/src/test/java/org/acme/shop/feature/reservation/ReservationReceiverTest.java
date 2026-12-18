package org.acme.shop.feature.reservation;

import org.acme.shop.cross.problem.ProblemDetail;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

/**
 * Drives the reservation slice end to end: HTTP -> ReservationReceiver (inbound-http-jsonapi) -> ReservationHandler
 * (core). A reservation is decided after {@code restaurant.confirm-delay} (200 ms in tests), so the tests wait for it.
 * The tables are shared by every test, so each test's guests leave afterwards.
 */
@QuarkusTest
class ReservationReceiverTest {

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
    void request_isPending_withTheBookingsLocation() {
        int id = given().contentType("application/json").body("{\"name\": \"pending-guest\", \"persons\": 3}")
            .when().post("/api/reservations")
            .then().statusCode(202)
            .body("name", is("pending-guest"))
            .body("persons", is(3))
            .body("status", is("PENDING"))
            .body("requestedAt", notNullValue())
            .body("$", not(hasKey("table")))
            .body("$", not(hasKey("decidedAt")))
            .extract().path("id");
        given().when().get("/api/reservations/" + id)
            .then().statusCode(200)
            .body("name", is("pending-guest"));
    }

    @Test
    void request_answersTheBookingsLocation() {
        given().contentType("application/json").body("{\"name\": \"located-guest\", \"persons\": 2}")
            .when().post("/api/reservations")
            .then().statusCode(202)
            .header("Location", matchesPattern(".*/api/reservations/\\d+"));
    }

    @Test
    void request_isConfirmed_atAFreeTable() {
        long id = request("confirmed-guest", 3);

        await().atMost(10, SECONDS).untilAsserted(() -> given().when().get("/api/reservations/" + id)
            .then().statusCode(200)
            .body("status", is("CONFIRMED"))
            .body("table", notNullValue())
            .body("decidedAt", notNullValue()));
    }

    @Test
    void request_isDeclined_whenNoFreeTableFits() {
        long id = request("crowd", 7);

        await().atMost(10, SECONDS).untilAsserted(() -> given().when().get("/api/reservations/" + id)
            .then().statusCode(200)
            .body("status", is("DECLINED"))
            .body("$", not(hasKey("table"))));
    }

    @Test
    void bookings_listsEveryBooking() {
        given().contentType("application/json").body("{\"name\": \"listed-guest\", \"persons\": 2}")
            .when().post("/api/reservations")
            .then().statusCode(202);

        given().when().get("/api/reservations")
            .then().statusCode(200)
            .body("name", hasItem("listed-guest"));
    }

    @Test
    void booking_unknownId_isNotFound() {
        given().when().get("/api/reservations/999999")
            .then().statusCode(404)
            .contentType("application/problem+json")
            .body("type", is("about:blank"));
    }

    @Test
    void leave_endsTheBooking_andFreesTheTable() {
        long id = request("leaving-guest", 2);
        int table = awaitConfirmed(id);

        given().when().post("/api/tables/" + table + "/leave")
            .then().statusCode(200)
            .body("id", is((int) id))
            .body("status", is("ENDED"))
            .body("endedAt", notNullValue());
        given().when().get("/api/tables")
            .then().statusCode(200)
            .body("find { it.number == " + table + " }.occupied", is(false));
    }

    @Test
    void leave_aFreeTable_isConflict() {
        given().when().post("/api/tables/5/leave")
            .then().statusCode(409)
            .contentType("application/problem+json")
            .body("type", is("https://example.org/problems/table-not-occupied"))
            .body("title", is("Table not occupied"))
            .body("status", is(409))
            .body("table", is(5));
    }

    @Test
    void leave_anUnknownTable_isNotFound() {
        given().when().post("/api/tables/9/leave")
            .then().statusCode(404)
            .contentType("application/problem+json")
            .body("type", is("about:blank"));
    }

    @Test
    void accepts_personsAsText() {
        given().contentType("application/json").body("{\"name\": \"text-guest\", \"persons\": \"4\"}")
            .when().post("/api/reservations")
            .then().statusCode(202).body("persons", is(4));
    }

    @Test
    void rejects_everyViolation_withPointerAndDetail() {
        given().contentType("application/json").body("{\"name\": \" \", \"persons\": \"abc\"}")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("type", is("https://example.org/problems/invalid-input"))
            .body("title", is("Invalid input"))
            .body("status", is(400))
            .body("$", not(hasKey("detail")))
            .body("$", not(hasKey("instance")))
            .body("$", not(hasKey("extensions")))
            .body("errors.pointer", contains("#/name", "#/persons"))
            .body("errors.detail", contains("must not be blank", "must be a number"));
    }

    @Test
    void rejects_personsNotPositive() {
        given().contentType("application/json").body("{\"name\": \"guest\", \"persons\": 0}")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#/persons"))
            .body("errors.detail", contains("must be greater than 0"));
    }

    @Test
    void rejects_nonNumericPersons() {
        given().contentType("application/json").body("{\"name\": \"rejected-guest\", \"persons\": \"abc\"}")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#/persons"))
            .body("errors.detail", contains("must be a number"));
        assertThat(reservationHandler.bookings()).extracting(Booking::name).doesNotContain("rejected-guest");
    }

    @Test
    void rejects_missingFields() {
        given().contentType("application/json").body("{}")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#/name", "#/persons"));
    }

    @Test
    void rejects_emptyBody_withPointerToTheWholeBody() {
        given().contentType("application/json")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#"))
            .body("errors.detail", contains("must not be empty"));
    }

    @Test
    void rejects_invalidJson_asInvalidInput() {
        given().contentType("application/json").body("{\"name\": \"guest\"")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("type", is("https://example.org/problems/invalid-input"))
            .body("errors.pointer", contains("#"))
            .body("errors.detail", contains("must be valid JSON"));
    }

    @Test
    void rejects_objectWhereAValueBelongs_withItsPointer() {
        given().contentType("application/json").body("{\"name\": \"guest\", \"persons\": {}}")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("type", is("https://example.org/problems/invalid-input"))
            .body("errors.pointer", contains("#/persons"))
            .body("errors.detail", contains("must be a single value"));
    }

    @Test
    void rejects_topLevelArray_withPointerToTheWholeBody() {
        given().contentType("application/json").body("[]")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#"))
            .body("errors.detail", contains("must be a single value"));
    }

    /**
     * Any other WebApplicationException thrown inside the class reaches the class's own mapper, not the global one, so
     * that mapper answers it as problem details too, whatever the caller accepts. No request makes this receiver
     * throw one (an unknown sub-path or a wrong content type is answered by the global mappers), so the mapper is
     * called directly.
     */
    @Test
    void otherWebApplicationException_isAboutBlankProblemDetails() {
        Response response = new ReservationReceiver().mapWebApplicationException(new NotFoundException());
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getMediaType()).hasToString("application/problem+json");
        assertThat(response.getEntity())
            .isEqualTo(new ProblemDetail(URI.create("about:blank"), "Not Found", 404, null, null, Map.of()));
    }

    private static long request(String name, int persons) {
        return given().contentType("application/json")
            .body("{\"name\": \"%s\", \"persons\": %d}".formatted(name, persons))
            .when().post("/api/reservations")
            .then().statusCode(202)
            .extract().<Number>path("id").longValue();
    }

    private int awaitConfirmed(long id) {
        await().atMost(10, SECONDS).until(() -> reservationHandler.booking(id).orElseThrow().status() == BookingStatus.CONFIRMED);
        return reservationHandler.booking(id).orElseThrow().table();
    }
}
