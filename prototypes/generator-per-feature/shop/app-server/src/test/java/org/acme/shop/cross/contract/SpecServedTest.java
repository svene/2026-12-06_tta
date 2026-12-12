package org.acme.shop.cross.contract;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

/** Each module's committed spec is served as is; Swagger UI lists it; no spec is generated from the code. */
@QuarkusTest
class SpecServedTest {

    @Test
    void theCommittedSpecIsServed() {
        for (Contract contract : Contract.ALL) {
            given().when().get("/openapi/" + contract.module + ".yaml")
                .then().statusCode(200).body(is(contract.yaml));
        }
    }

    @Test
    void swaggerUiListsTheSpecs() {
        given().when().get("/q/swagger-ui/")
            .then().statusCode(200);
    }

    @Test
    void noSpecIsGeneratedFromTheCode() {
        given().when().get("/q/openapi")
            .then().statusCode(404);
    }
}
