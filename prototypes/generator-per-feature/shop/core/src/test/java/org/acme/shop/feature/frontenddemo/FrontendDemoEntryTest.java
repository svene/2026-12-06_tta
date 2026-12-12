package org.acme.shop.feature.frontenddemo;

import jakarta.validation.ConstraintViolation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** parse() returns a FrontendDemoEntry or every violation, each at its field; the constructor throws. No Quarkus needed. */
class FrontendDemoEntryTest {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 24);
    private static final LocalDate TO = LocalDate.of(2026, 12, 26);

    @Test
    void parse_returnsEntry_forValidText() {
        assertThat(FrontendDemoEntry.parse("guest", " 3 ", "2026-12-24", "2026-12-26"))
            .isEqualTo(new FrontendDemoEntry("guest", 3, FROM, TO));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void parse_returnsInvalid_forBlankText(String blank) {
        assertThat(fields(FrontendDemoEntry.parse(blank, blank, blank, blank)))
            .containsExactlyInAnyOrder("name: must not be blank", "quantity: must not be blank",
                "from: must not be blank", "to: must not be blank");
    }

    @Test
    void parse_returnsInvalid_forNameLongerThan20() {
        assertThat(fields(FrontendDemoEntry.parse("x".repeat(21), "3", "2026-12-24", "2026-12-26")))
            .containsExactly("name: size must be between 0 and 20");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "1234567890"})
    void parse_returnsInvalid_forNonNumericQuantity(String quantity) {
        assertThat(fields(FrontendDemoEntry.parse("guest", quantity, "2026-12-24", "2026-12-26")))
            .containsExactly("quantity: must be a number");
    }

    @Test
    void parse_returnsInvalid_forQuantityOutOfRange() {
        assertThat(fields(FrontendDemoEntry.parse("guest", "0", "2026-12-24", "2026-12-26")))
            .containsExactly("quantity: must be greater than or equal to 1");
        assertThat(fields(FrontendDemoEntry.parse("guest", "11", "2026-12-24", "2026-12-26")))
            .containsExactly("quantity: must be less than or equal to 10");
    }

    @ParameterizedTest
    @ValueSource(strings = {"24.12.2026", "2026-02-30", "tomorrow"})
    void parse_returnsInvalid_forTextThatIsNoDate(String date) {
        assertThat(fields(FrontendDemoEntry.parse("guest", "3", date, "2026-12-26")))
            .containsExactly("from: must be a date");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-24", "2026-12-23"})
    void parse_returnsInvalid_atTo_whenToIsNotAfterFrom(String to) {
        assertThat(fields(FrontendDemoEntry.parse("guest", "3", "2026-12-24", to)))
            .containsExactly("to: must be after from");
    }

    @Test
    void parse_checksTheTypedConstraints_onlyOnceTheTextIsValid() {
        assertThat(fields(FrontendDemoEntry.parse("guest", "0", "abc", "2026-12-26")))
            .containsExactly("from: must be a date");
    }

    @Test
    void constructor_throws_forTrustedDataThatIsInvalid() {
        assertThatThrownBy(() -> new FrontendDemoEntry("guest", 3, TO, FROM)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Each violation as "field: message"; the field is the last node of the path, as the Receivers report it. */
    private static List<String> fields(ParsedFrontendDemoEntry result) {
        assertThat(result).isInstanceOf(ParsedFrontendDemoEntry.Invalid.class);
        return ((ParsedFrontendDemoEntry.Invalid) result).violations().stream()
            .map(FrontendDemoEntryTest::field)
            .toList();
    }

    private static String field(ConstraintViolation<FrontendDemoEntry> violation) {
        String last = null;
        for (var node : violation.getPropertyPath()) {
            last = node.getName();
        }
        return last + ": " + violation.getMessage();
    }
}
