package org.acme.shop.feature.order;

import jakarta.validation.ConstraintViolation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** parse() returns a Order or every violation; the constructor throws. No Quarkus needed. */
class OrderTest {

    @Test
    void parse_returnsOrder_forValidInput() {
        assertThat(Order.parse("soup", 3)).isEqualTo(new Order("soup", 3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void parse_returnsInvalid_forBlankItem(String item) {
        assertThat(messages(Order.parse(item, 3))).containsExactly("must not be blank");
    }

    @Test
    void parse_returnsInvalid_forNullItem() {
        assertThat(messages(Order.parse(null, 3))).containsExactly("must not be blank");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void parse_returnsInvalid_forQuantityNotPositive(int quantity) {
        assertThat(messages(Order.parse("soup", quantity))).containsExactly("must be greater than 0");
    }

    @Test
    void parse_reportsEveryViolation() {
        assertThat(messages(Order.parse(" ", 0))).containsExactlyInAnyOrder("must not be blank", "must be greater than 0");
    }

    // --- parse(String, String): text input ---

    @ParameterizedTest
    @ValueSource(strings = {"1", " 42 ", "+7"})
    void parseText_returnsOrder_forNumericQuantity(String quantity) {
        assertThat(Order.parse("soup", quantity)).isEqualTo(new Order("soup", Integer.parseInt(quantity.trim())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "1 2", "1234567890"})
    void parseText_returnsInvalid_forNonNumericQuantity(String quantity) {
        assertThat(messages(Order.parse("soup", quantity))).containsExactly("must be a number");
    }

    @Test
    void parseText_returnsInvalid_forMissingQuantity() {
        assertThat(messages(Order.parse("soup", (String) null))).containsExactly("must not be blank");
    }

    @Test
    void parseText_appliesTheIntConstraints_afterConversion() {
        assertThat(messages(Order.parse("soup", "0"))).containsExactly("must be greater than 0");
    }

    @Test
    void parseText_reportsBlankItemAndNonNumericQuantityTogether() {
        assertThat(messages(Order.parse("", "abc"))).containsExactlyInAnyOrder("must not be blank", "must be a number");
    }

    @Test
    void violations_nameTheField() {
        var invalid = (ParsedOrder.Invalid) Order.parse("soup", "abc");
        // Receivers report the last node of the path ("Order.quantity") as the field.
        assertThat(invalid.violations()).extracting(v -> v.getPropertyPath().toString()).containsExactly("Order.quantity");
    }

    @Test
    void constructor_throws_forTrustedDataThatIsInvalid() {
        assertThatThrownBy(() -> new Order("soup", 0)).isInstanceOf(IllegalArgumentException.class);
    }

    private static List<String> messages(ParsedOrder result) {
        assertThat(result).isInstanceOf(ParsedOrder.Invalid.class);
        return ((ParsedOrder.Invalid) result).violations().stream().map(ConstraintViolation::getMessage).toList();
    }
}
