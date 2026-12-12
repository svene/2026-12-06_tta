package org.acme.shop.cross.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.hamcrest.Matchers.hasItem;

/**
 * Layer 3 of the Contract test: for every operation with a JSON or form request body and every required property of
 * its schema, the schema's {@code example} without that property must be a 400 whose problem details point at it.
 */
@QuarkusTest
@InvalidInput
class RequiredFieldsTest {

    private static final String JSON = "application/json";
    private static final String FORM = "application/x-www-form-urlencoded";

    @TestFactory
    Stream<DynamicTest> everyRequiredPropertyIsChecked() {
        List<DynamicTest> tests = new ArrayList<>();
        for (Contract contract : Contract.ALL) {
            contract.spec.getPaths().forEach((template, item) -> item.readOperationsMap().forEach((verb, operation) -> {
                if (operation.getRequestBody() == null || operation.getRequestBody().getContent() == null) {
                    return;
                }
                boolean form = operation.getRequestBody().getContent().containsKey(FORM);
                MediaType body = operation.getRequestBody().getContent().get(form ? FORM : JSON);
                if (body == null || body.getSchema() == null) {
                    return;
                }
                String name = verb + " " + template;
                Schema<?> schema = resolve(contract, body.getSchema());
                if (!(example(schema) instanceof Map<?, ?> example)) {
                    tests.add(DynamicTest.dynamicTest(name + ": example", () -> fail(name + ": the request body schema has no example")));
                    return;
                }
                List<String> required = schema.getRequired() == null ? List.of() : schema.getRequired();
                for (String property : required) {
                    tests.add(DynamicTest.dynamicTest(name + " without " + property, () -> {
                        assertThat(template).as("path parameters are not supported here yet").doesNotContain("{");
                        Map<Object, Object> invalid = new LinkedHashMap<>(example);
                        invalid.remove(property);
                        (form ? given().contentType(FORM).formParams(stringKeys(invalid)) : given().contentType(JSON).body(invalid))
                            .when().request(verb.name(), template)
                            .then().statusCode(400)
                            .body("errors.pointer", hasItem("#/" + property));
                    }));
                }
            }));
        }
        return tests.stream();
    }

    /** The parser keeps an inline schema's {@code example} as a JSON tree, a component schema's as a map. */
    private static Object example(Schema<?> schema) {
        return schema.getExample() instanceof JsonNode tree
            ? new ObjectMapper().convertValue(tree, Map.class)
            : schema.getExample();
    }

    private static Map<String, Object> stringKeys(Map<Object, Object> fields) {
        Map<String, Object> form = new LinkedHashMap<>();
        fields.forEach((name, value) -> form.put(String.valueOf(name), value));
        return form;
    }

    private static Schema<?> resolve(Contract contract, Schema<?> schema) {
        return schema.get$ref() == null
            ? schema
            : contract.spec.getComponents().getSchemas().get(schema.get$ref().substring("#/components/schemas/".length()));
    }
}
