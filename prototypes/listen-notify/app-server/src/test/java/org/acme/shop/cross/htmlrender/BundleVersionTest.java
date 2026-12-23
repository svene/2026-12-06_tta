package org.acme.shop.cross.htmlrender;

import org.acme.shop.cross.htmlrender.infra.Shell;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;

/**
 * Every answer to htmx names the Bundle version of the shell, so an open page notices a new server. Other callers' answers
 * do not.
 */
@QuarkusTest
class BundleVersionTest {

    private static final String HEADER = "TTA-Bundle";

    @Test
    void componentRoute_namesTheBundleVersion() {
        htmx().when().get("/uiroute/RestaurantPage")
            .then().statusCode(200)
            .header(HEADER, matchesPattern("[A-Z0-9]+"))
            .header(HEADER, is(Shell.bundleVersion()));
    }

    /** Seven persons fit no table, so the request seats nobody. */
    @Test
    void action_namesTheBundleVersion() {
        htmx().contentType(ContentType.URLENC).formParam("name", "Version").formParam("persons", "7")
            .when().post("/reservations")
            .then().statusCode(204)
            .header(HEADER, is(Shell.bundleVersion()));
    }

    @Test
    void invalidInput_namesTheBundleVersion() {
        htmx().contentType(ContentType.URLENC).formParam("name", " ").formParam("persons", "2")
            .when().post("/reservations")
            .then().statusCode(400)
            .header(HEADER, is(Shell.bundleVersion()));
    }

    /** What an old page gets when it asks for a Component route the new version no longer has. */
    @Test
    void unknownComponentRoute_namesTheBundleVersion() {
        htmx().when().get("/uiroute/NoSuchRoute")
            .then().statusCode(404)
            .header(HEADER, is(Shell.bundleVersion()));
    }

    /** The same for an Action that is gone: no resource matches the path. */
    @Test
    void unknownAction_namesTheBundleVersion() {
        htmx().when().post("/no-such-action")
            .then().statusCode(404)
            .header(HEADER, is(Shell.bundleVersion()));
    }

    @Test
    void pageUrl_doesNot_theShellNamesItsBundle() {
        htmx().when().get("/restaurant")
            .then().statusCode(200)
            .header(HEADER, nullValue());
    }

    @Test
    void restApi_doesNot() {
        given().accept(ContentType.JSON)
            .when().get("/api/reservations")
            .then().statusCode(200)
            .header(HEADER, nullValue());
    }

    /** A request as the {@code hono} extension sends it. */
    private static RequestSpecification htmx() {
        return given().header("HX-Request", "true").accept("application/json, application/problem+json, text/html;q=0.9");
    }
}
