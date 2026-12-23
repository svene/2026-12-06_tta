package org.acme.shop.cross.table;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

/**
 * Drives the tables end to end: HTTP -> TableReceiver (inbound-http-jsonapi) -> TableHandler (core). The test seats a
 * guest directly through TableHandler and frees the table afterwards, so other tests find every table free.
 */
@QuarkusTest
class TableReceiverTest {

    @Inject
    TableHandler tableHandler;

    private Integer seated;

    @AfterEach
    void free() {
        if (seated != null) {
            tableHandler.free(seated);
        }
    }

    @Test
    void tables_listsEveryTableWithItsSeats() {
        given().when().get("/api/tables")
            .then().statusCode(200)
            .body("number", contains(1, 2, 3, 4, 5))
            .body("seats", contains(2, 2, 4, 4, 6));
    }

    @Test
    void tables_showWhoSitsAtAnOccupiedTable() {
        seated = tableHandler.occupySmallestFree("table-guest", 5).orElseThrow().number();

        given().when().get("/api/tables")
            .then().statusCode(200)
            .body("find { it.number == %d }.occupied".formatted(seated), is(true))
            .body("find { it.number == %d }.guest".formatted(seated), is("table-guest"))
            .body("find { it.number == %d }.persons".formatted(seated), is(5))
            .body("find { it.number == 1 }.occupied", is(false))
            .body("find { it.number == 1 }", not(hasKey("guest")));
    }
}
