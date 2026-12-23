package org.acme.shop.cross.htmlrender;

import org.acme.shop.cross.htmlrender.app.UiPage;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

/**
 * The pages: every Page URL answers the shell, an unknown path is a 404, and {@code /} redirects to the default page.
 * The Page URLs come from {@link UiPage}, so a new page is covered without a change here.
 */
@QuarkusTest
class PagesTest {

    private static final String SHELL_MARK = "<main id=\"app\"";

    static List<String> pageUrls() {
        return Arrays.stream(UiPage.values()).map(UiPage::path).toList();
    }

    private static String defaultPage() {
        return UiPage.values()[0].path();
    }

    @ParameterizedTest
    @MethodSource("pageUrls")
    void pageUrl_answersTheShell(String url) {
        given().accept("text/html")
            .when().get(url)
            .then().statusCode(200)
            .contentType("text/html")
            .header("Cache-Control", is("no-cache"))
            .body(containsString(SHELL_MARK));
    }

    /** A Page URL has one answer: htmx's own requests get the shell too, never an envelope or a fragment. */
    @ParameterizedTest
    @MethodSource("pageUrls")
    void pageUrl_answersTheShell_whateverTheHtmxHeaders(String url) {
        for (Map<String, String> headers : List.of(
            Map.of("HX-Request", "true"),
            Map.of("HX-Request", "true", "HX-Request-Type", "partial"),
            Map.of("HX-Request", "true", "HX-Request-Type", "full"))) {
            given().headers(headers)
                .when().get(url)
                .then().statusCode(200)
                .contentType("text/html")
                .body(containsString(SHELL_MARK));
        }
    }

    @Test
    void unknownPath_isNotFound() {
        given().accept("text/html")
            .when().get("/no-such-page")
            .then().statusCode(404);
    }

    @Test
    void root_redirectsToTheDefaultPage() {
        given().redirects().follow(false)
            .when().get("/")
            .then().statusCode(302)
            .header("Location", is(defaultPage()));
    }
}
