package org.acme.shop.feature.reservation;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.lang.reflect.Constructor;
import java.util.Set;

import static org.acme.shop.cross.validation.ConstructorValidation.declaredConstructor;
import static org.acme.shop.cross.validation.ConstructorValidation.validateParameters;

/**
 * A domain value in the "parse, don't validate" shape: the constraints sit on the components, once, and an
 * {@code Reservation} exists only if they hold. Untrusted input goes through {@link #parse(String, int)} or
 * {@link #parse(String, String)}, which return either a {@code Reservation} or a {@link ParsedReservation.Invalid};
 * {@code ValidationArchitectureTest} stops inbound modules from calling the constructor.
 */
public record Reservation(@NotBlank String name, @Positive int persons) implements ParsedReservation {

    private static final Constructor<Reservation> CANONICAL_CONSTRUCTOR = declaredConstructor(Reservation.class, String.class, int.class);
    private static final Constructor<Reservation> TEXT_CONSTRUCTOR = declaredConstructor(Reservation.class, String.class, String.class);

    /** For trusted data only: throws {@link IllegalArgumentException} on a violation. */
    public Reservation {
        Set<ConstraintViolation<Reservation>> violations = validate(name, persons);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
    }

    /**
     * Never invoked: it only exists so Bean Validation can check text input against its parameter constraints
     * (see {@link #parse(String, String)}). Records require it to delegate to the canonical one. A blank persons
     * passes {@code @Pattern} on purpose, so it is reported only as "must not be blank".
     */
    private Reservation(@NotBlank String name,
                            @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String persons) {
        this(name, Integer.parseInt(persons.trim()));
    }

    /**
     * For text input, e.g. a form field or a JSON string: checks that {@code persons} is a number (at most 9 digits,
     * so it always fits an {@code int}), then applies the same constraints as {@link #parse(String, int)}.
     */
    public static ParsedReservation parse(String name, String persons) {
        Set<ConstraintViolation<Reservation>> violations = validateParameters(TEXT_CONSTRUCTOR, name, persons);
        return violations.isEmpty()
            ? parse(name, Integer.parseInt(persons.trim()))
            : new ParsedReservation.Invalid(violations);
    }

    public static ParsedReservation parse(String name, int persons) {
        Set<ConstraintViolation<Reservation>> violations = validate(name, persons);
        return violations.isEmpty()
            ? new Reservation(name, persons)
            : new ParsedReservation.Invalid(violations);
    }

    private static Set<ConstraintViolation<Reservation>> validate(String name, int persons) {
        return validateParameters(CANONICAL_CONSTRUCTOR, name, persons);
    }
}
