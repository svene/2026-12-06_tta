package org.acme.shop.feature.reservation;

import jakarta.validation.ConstraintViolation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** parse() returns a Reservation or every violation; the constructor throws. No Quarkus needed. */
class ReservationTest {

    @Test
    void parse_returnsReservation_forValidInput() {
        assertThat(ParsedReservation.parse("guest", 3)).isEqualTo(new Reservation("guest", 3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void parse_returnsInvalid_forBlankName(String name) {
        assertThat(messages(ParsedReservation.parse(name, 3))).containsExactly("must not be blank");
    }

    @Test
    void parse_returnsInvalid_forNullName() {
        assertThat(messages(ParsedReservation.parse(null, 3))).containsExactly("must not be blank");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void parse_returnsInvalid_forPersonsNotPositive(int persons) {
        assertThat(messages(ParsedReservation.parse("guest", persons))).containsExactly("must be greater than 0");
    }

    @Test
    void parse_reportsEveryViolation() {
        assertThat(messages(ParsedReservation.parse(" ", 0))).containsExactlyInAnyOrder("must not be blank", "must be greater than 0");
    }

    // --- parse(String, String): text input ---

    @ParameterizedTest
    @ValueSource(strings = {"1", " 42 ", "+7"})
    void parseText_returnsReservation_forNumericPersons(String persons) {
        assertThat(ParsedReservation.parse("guest", persons)).isEqualTo(new Reservation("guest", Integer.parseInt(persons.trim())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "1 2", "1234567890"})
    void parseText_returnsInvalid_forNonNumericPersons(String persons) {
        assertThat(messages(ParsedReservation.parse("guest", persons))).containsExactly("must be a number");
    }

    @Test
    void parseText_returnsInvalid_forMissingPersons() {
        assertThat(messages(ParsedReservation.parse("guest", (String) null))).containsExactly("must not be blank");
    }

    @Test
    void parseText_appliesTheIntConstraints_afterConversion() {
        assertThat(messages(ParsedReservation.parse("guest", "0"))).containsExactly("must be greater than 0");
    }

    @Test
    void parseText_reportsBlankNameAndNonNumericPersonsTogether() {
        assertThat(messages(ParsedReservation.parse("", "abc"))).containsExactlyInAnyOrder("must not be blank", "must be a number");
    }

    @Test
    void violations_nameTheField() {
        var invalid = (ParsedReservation.Invalid) ParsedReservation.parse("guest", "abc");
        // Receivers report the last node of the path ("Reservation.persons") as the field.
        assertThat(invalid.violations()).extracting(v -> v.getPropertyPath().toString()).containsExactly("Reservation.persons");
    }

    @Test
    void constructor_throws_forTrustedDataThatIsInvalid() {
        assertThatThrownBy(() -> new Reservation("guest", 0)).isInstanceOf(IllegalArgumentException.class);
    }

    private static List<String> messages(ParsedReservation result) {
        assertThat(result).isInstanceOf(ParsedReservation.Invalid.class);
        return ((ParsedReservation.Invalid) result).violations().stream().map(ConstraintViolation::getMessage).toList();
    }
}
