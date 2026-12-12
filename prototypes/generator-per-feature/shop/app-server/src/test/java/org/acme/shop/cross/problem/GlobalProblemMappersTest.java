package org.acme.shop.cross.problem;

import org.acme.shop.cross.contract.InvalidInput;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

/**
 * The global mappers: problem details of the type {@code about:blank} for a JSON caller, nothing new for any other.
 * Invalid-input tests: the spec documents these errors once, in its description, not per operation.
 */
@QuarkusTest
@InvalidInput
class GlobalProblemMappersTest {

    /** Throws, so the {@code 500} mapper has something to answer. Test code only. */
    @Path("/test/failing")
    public static class FailingResource {

        @GET
        @Produces("application/json")
        public String fail() {
            throw new IllegalStateException("a secret the body must not show");
        }
    }

    @Test
    void unknownPath_isNotFound_forAJsonCaller() {
        given().accept("application/json")
            .when().get("/api/no-such-resource")
            .then().statusCode(404)
            .contentType("application/problem+json")
            .body("type", is("about:blank"))
            .body("title", is("Not Found"))
            .body("status", is(404))
            .body("$", not(hasKey("detail")));
    }

    @Test
    void wrongMethod_isMethodNotAllowed_forAJsonCaller() {
        given().accept("application/json")
            .when().get("/api/reservations")
            .then().statusCode(405)
            .contentType("application/problem+json")
            .body("type", is("about:blank"))
            .body("title", is("Method Not Allowed"))
            .body("status", is(405));
    }

    @Test
    void anythingThrown_isServerError_withoutTheException() {
        given().accept("application/json")
            .when().get("/test/failing")
            .then().statusCode(500)
            .contentType("application/problem+json")
            .body("type", is("about:blank"))
            .body("title", is("Internal Server Error"))
            .body("status", is(500))
            .body("$", not(hasKey("detail")));
    }

    /** A caller that accepts only problem details cannot get the endpoint's application/json, but gets its 406 as them. */
    @Test
    void problemJsonOnlyCaller_isNotAcceptable_asProblemDetails() {
        given().accept("application/problem+json")
            .when().get("/test/failing")
            .then().statusCode(406)
            .contentType("application/problem+json")
            .body("type", is("about:blank"))
            .body("title", is("Not Acceptable"))
            .body("status", is(406));
    }

    @Test
    void wrongContentType_isUnsupportedMediaType_forAJsonCaller() {
        given().accept("application/json").contentType("text/plain").body("name=guest")
            .when().post("/api/reservations")
            .then().statusCode(415)
            .contentType("application/problem+json")
            .body("type", is("about:blank"))
            .body("title", is("Unsupported Media Type"))
            .body("status", is(415));
    }

    @Test
    void htmlCaller_isLeftAlone() {
        given().accept("text/html,application/xhtml+xml,*/*;q=0.8")
            .when().get("/api/no-such-resource")
            .then().statusCode(404)
            .header("Content-Type", not(startsWith("application/problem+json")));
    }

    /** curl's default: a wildcard alone is no JSON caller. */
    @Test
    void wildcardCaller_isLeftAlone() {
        given().accept("*/*")
            .when().get("/api/no-such-resource")
            .then().statusCode(404)
            .header("Content-Type", not(startsWith("application/problem+json")));
    }
}
