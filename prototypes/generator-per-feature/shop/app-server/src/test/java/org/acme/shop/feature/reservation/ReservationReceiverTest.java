package org.acme.shop.feature.reservation;

import org.acme.shop.cross.contract.InvalidInput;
import org.acme.shop.cross.problem.ProblemDetail;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

/** Drives the reservation slice end to end: HTTP -> ReservationReceiver (inbound-http-jsonapi) -> ReservationHandler (core). */
@QuarkusTest
class ReservationReceiverTest {

    @Inject
    ReservationHandler reservationHandler;

    @Test
    void accepts_validInput() {
        given().contentType("application/json").body("{\"name\": \"accepted-guest\", \"persons\": 3}")
            .when().post("/api/reservations")
            .then().statusCode(201).body("message", is("accepted-guest: 3 persons"));
        assertThat(reservationHandler.accepted()).contains(new Reservation("accepted-guest", 3));
    }

    @Test
    @InvalidInput
    void accepts_personsAsText() {
        given().contentType("application/json").body("{\"name\": \"text-guest\", \"persons\": \"4\"}")
            .when().post("/api/reservations")
            .then().statusCode(201);
    }

    @Test
    @InvalidInput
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
    @InvalidInput
    void rejects_personsNotPositive() {
        given().contentType("application/json").body("{\"name\": \"guest\", \"persons\": 0}")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#/persons"))
            .body("errors.detail", contains("must be greater than 0"));
    }

    @Test
    @InvalidInput
    void rejects_nonNumericPersons() {
        given().contentType("application/json").body("{\"name\": \"rejected-guest\", \"persons\": \"abc\"}")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#/persons"))
            .body("errors.detail", contains("must be a number"));
        assertThat(reservationHandler.accepted()).extracting(Reservation::name).doesNotContain("rejected-guest");
    }

    @Test
    @InvalidInput
    void rejects_missingFields() {
        given().contentType("application/json").body("{}")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#/name", "#/persons"));
    }

    @Test
    @InvalidInput
    void rejects_emptyBody_withPointerToTheWholeBody() {
        given().contentType("application/json")
            .when().post("/api/reservations")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#"))
            .body("errors.detail", contains("must not be empty"));
    }

    @Test
    @InvalidInput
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
    @InvalidInput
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
    @InvalidInput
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
}
