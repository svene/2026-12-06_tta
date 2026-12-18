package org.acme.shop.feature.reservation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.acme.shop.cross.validation.DomainValue;
import org.acme.shop.cross.validation.TextForm;

/**
 * A domain value in the "parse, don't validate" shape: the constraints sit on the components, once, and an
 * {@code Reservation} exists only if they hold. Untrusted input goes through {@link ParsedReservation#parse(String, int)}
 * or {@link ParsedReservation#parse(String, String)}, generated with {@link ReservationConstraints} by the
 * validation-processor (PROTOTYPE tta#59).
 */
@DomainValue
public record Reservation(@NotBlank String name, @Positive int persons) implements ParsedReservation {

    /** For trusted data only: throws {@link IllegalArgumentException} on a violation. */
    public Reservation {
        ReservationConstraints.requireValid(name, persons);
    }

    /**
     * Never invoked: it only carries the constraints for text input (see {@link ParsedReservation#parse(String, String)}).
     * Records require it to delegate to the canonical one. A blank persons passes {@code @Pattern} on purpose, so it is
     * reported only as "must not be blank".
     */
    @TextForm
    private Reservation(@NotBlank String name,
                            @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String persons) {
        this(name, Integer.parseInt(persons.trim()));
    }
}
