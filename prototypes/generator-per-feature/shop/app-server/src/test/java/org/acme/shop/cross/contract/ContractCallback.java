package org.acme.shop.cross.contract;

import io.quarkus.test.junit.callback.QuarkusTestBeforeEachCallback;
import io.quarkus.test.junit.callback.QuarkusTestMethodContext;
import io.restassured.RestAssured;

/**
 * Before each {@code @QuarkusTest} method: adds {@link ContractFilter} to RestAssured once, and notes whether the test
 * is an {@link InvalidInput} test. Registered in {@code META-INF/services}, so no test needs a change.
 */
public class ContractCallback implements QuarkusTestBeforeEachCallback {

    @Override
    public void beforeEach(QuarkusTestMethodContext context) {
        if (!RestAssured.filters().contains(ContractFilter.INSTANCE)) {
            RestAssured.filters(ContractFilter.INSTANCE);
        }
        ContractFilter.invalidInput = context.getTestMethod().isAnnotationPresent(InvalidInput.class)
            || context.getTestInstance().getClass().isAnnotationPresent(InvalidInput.class);
    }
}
