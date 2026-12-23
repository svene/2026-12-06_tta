package org.acme.shop.cross.htmlrender;

import org.acme.shop.cross.htmlrender.infra.Shell;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The bundle the shell names and the Message catalogs the bundle names are served, and the browser may keep them for good,
 * since their names hold their hashes.
 */
@QuarkusTest
class BundleTest {

    private static final Pattern BUNDLE = Pattern.compile("<script src=\"(/js/hono/hx-hono-[A-Z0-9]+\\.js)\">");
    private static final Pattern CATALOG = Pattern.compile("/i18n/[A-Za-z-]+-[A-Z0-9]+\\.json");

    @Test
    void bundleOfTheShell_isCachedForGood() {
        Matcher bundle = BUNDLE.matcher(Shell.html());
        assertTrue(bundle.find(), "the shell loads no " + BUNDLE);
        given()
            .when().get(bundle.group(1))
            .then().statusCode(200)
            .header("Cache-Control", is("public, immutable, max-age=31536000"));
    }

    /** A project whose only language is English has no catalog to fetch. */
    @Test
    void catalogOfTheBundle_isCachedForGood() {
        Matcher bundle = BUNDLE.matcher(Shell.html());
        assertTrue(bundle.find(), "the shell loads no " + BUNDLE);
        Matcher catalog = CATALOG.matcher(given().when().get(bundle.group(1)).then().extract().asString());
        assumeTrue(catalog.find(), "the bundle names no Message catalog");
        given()
            .when().get(catalog.group())
            .then().statusCode(200)
            .header("Cache-Control", is("public, immutable, max-age=31536000"));
    }

    @Test
    void unknownCatalog_isNotFound_andNotCached() {
        given()
            .when().get("/i18n/de-00000000.json")
            .then().statusCode(404)
            .header("Cache-Control", not(containsString("immutable")));
    }

    /** The bundle of another version: were its 404 cached, the browser would keep it after the bundle is there. */
    @Test
    void unknownBundle_isNotFound_andNotCached() {
        given()
            .when().get("/js/hono/hx-hono-00000000.js")
            .then().statusCode(404)
            .header("Cache-Control", not(containsString("immutable")));
    }
}
