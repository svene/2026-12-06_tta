package org.acme.shop.feature.order;

import org.acme.shop.cross.table.TableHandler;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

/**
 * Drives the order slice end to end: HTTP -> OrderReceiver (inbound-http-jsonapi) -> OrderHandler (core). A guest is
 * seated directly through TableHandler before each test and the table is freed afterwards, which also drops its
 * orders. The tests do not check the order's status: it is IN_KITCHEN at once, or SENT first when Kafka carries it.
 */
@QuarkusTest
class OrderReceiverTest {

    @Inject
    TableHandler tableHandler;

    @Inject
    OrderHandler orderHandler;

    private int table;

    @BeforeEach
    void seat() {
        table = tableHandler.occupySmallestFree("order-guest", 2).orElseThrow().number();
    }

    @AfterEach
    void free() {
        if (tableHandler.isOccupied(table)) {
            tableHandler.free(table);
        }
    }

    @Test
    void place_atAnOccupiedTable_isCreated() {
        given().contentType("application/json").body("{\"item\": \"Soup\", \"quantity\": 2}")
            .when().post("/api/tables/" + table + "/orders")
            .then().statusCode(201)
            .contentType("application/json")
            .body("id", notNullValue())
            .body("table", is(table))
            .body("item", is("Soup"))
            .body("quantity", is(2))
            .body("status", notNullValue())
            .body("placedAt", notNullValue());
    }

    @Test
    void orders_listsThePlacedOrders() {
        place("Bread", "1");

        given().when().get("/api/orders")
            .then().statusCode(200)
            .body("item", hasItem("Bread"));
    }

    @Test
    void leaving_dropsTheTablesOrders() {
        place("Salad", "1");

        tableHandler.free(table);

        given().when().get("/api/orders")
            .then().statusCode(200)
            .body("item", not(hasItem("Salad")));
    }

    @Test
    void place_atAFreeTable_isConflict() {
        tableHandler.free(table);

        given().contentType("application/json").body("{\"item\": \"Soup\", \"quantity\": 1}")
            .when().post("/api/tables/" + table + "/orders")
            .then().statusCode(409)
            .contentType("application/problem+json")
            .body("type", is("https://example.org/problems/table-not-occupied"))
            .body("status", is(409))
            .body("table", is(table));
    }

    @Test
    void place_atAnUnknownTable_isNotFound() {
        given().contentType("application/json").body("{\"item\": \"Soup\", \"quantity\": 1}")
            .when().post("/api/tables/9/orders")
            .then().statusCode(404)
            .contentType("application/problem+json")
            .body("type", is("about:blank"));
    }

    @Test
    void rejects_everyViolation_withPointerAndDetail() {
        given().contentType("application/json").body("{\"item\": \" \", \"quantity\": \"abc\"}")
            .when().post("/api/tables/" + table + "/orders")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("type", is("https://example.org/problems/invalid-input"))
            .body("errors.pointer", contains("#/item", "#/quantity"))
            .body("errors.detail", contains("must not be blank", "must be a number"));
        assertThat(orderHandler.orders(table)).isEmpty();
    }

    @Test
    void rejects_quantityNotPositive() {
        given().contentType("application/json").body("{\"item\": \"Soup\", \"quantity\": 0}")
            .when().post("/api/tables/" + table + "/orders")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#/quantity"))
            .body("errors.detail", contains("must be greater than 0"));
    }

    @Test
    void rejects_emptyBody_withPointerToTheWholeBody() {
        given().contentType("application/json")
            .when().post("/api/tables/" + table + "/orders")
            .then().statusCode(400)
            .contentType("application/problem+json")
            .body("errors.pointer", contains("#"))
            .body("errors.detail", contains("must not be empty"));
    }

    private void place(String item, String quantity) {
        given().contentType("application/json").body("{\"item\": \"%s\", \"quantity\": %s}".formatted(item, quantity))
            .when().post("/api/tables/" + table + "/orders")
            .then().statusCode(201);
    }
}
