package org.acme.shop.feature.frontenddemo;

import org.acme.shop.cross.validation.IsoDate;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.lang.reflect.Constructor;
import java.time.LocalDate;
import java.util.Set;

import static org.acme.shop.cross.validation.ConstructorValidation.declaredConstructor;
import static org.acme.shop.cross.validation.ConstructorValidation.validateParameters;

/**
 * What the Frontend demo form submits, in the "parse, don't validate" shape: the Domain constraints sit on the
 * components and on the constructor ({@link ToAfterFrom}, a rule across two fields), once, and an entry exists only
 * if they hold. Untrusted input goes through {@link #parse(String, String, String, String)}, which returns either an
 * entry or a {@link ParsedFrontendDemoEntry.Invalid}. The form's Field constraints are read from the components
 * ({@code FieldConstraints.of}); the rule across fields is checked on the server only.
 */
public record FrontendDemoEntry(@NotBlank @Size(max = 20) String name,
                                @Min(1) @Max(10) int quantity,
                                @NotNull LocalDate from,
                                @NotNull LocalDate to) implements ParsedFrontendDemoEntry {

    private static final Constructor<FrontendDemoEntry> CANONICAL_CONSTRUCTOR =
        declaredConstructor(FrontendDemoEntry.class, String.class, int.class, LocalDate.class, LocalDate.class);
    private static final Constructor<FrontendDemoEntry> TEXT_CONSTRUCTOR =
        declaredConstructor(FrontendDemoEntry.class, String.class, String.class, String.class, String.class);

    /** For trusted data only: throws {@link IllegalArgumentException} on a violation. */
    @ToAfterFrom
    public FrontendDemoEntry {
        Set<ConstraintViolation<FrontendDemoEntry>> violations = validate(name, quantity, from, to);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
    }

    /**
     * Never invoked: it only exists so Bean Validation can check text input against its parameter constraints
     * (see {@link #parse(String, String, String, String)}). Records require it to delegate to the canonical one.
     * Blank text passes {@code @Pattern} and {@code @IsoDate} on purpose, so it is reported only as "must not be blank".
     */
    private FrontendDemoEntry(@NotBlank @Size(max = 20) String name,
                              @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String quantity,
                              @NotBlank @IsoDate String from,
                              @NotBlank @IsoDate String to) {
        this(name, Integer.parseInt(quantity.strip()), LocalDate.parse(from.strip()), LocalDate.parse(to.strip()));
    }

    /**
     * For text input, e.g. form fields: checks that {@code quantity} is a number and the dates are ISO dates
     * ({@code 2026-12-24}, what a date input sends), then applies the same constraints as
     * {@link #parse(String, int, LocalDate, LocalDate)}.
     */
    public static ParsedFrontendDemoEntry parse(String name, String quantity, String from, String to) {
        Set<ConstraintViolation<FrontendDemoEntry>> violations = validateParameters(TEXT_CONSTRUCTOR, name, quantity, from, to);
        return violations.isEmpty()
            ? parse(name, Integer.parseInt(quantity.strip()), LocalDate.parse(from.strip()), LocalDate.parse(to.strip()))
            : new ParsedFrontendDemoEntry.Invalid(violations);
    }

    public static ParsedFrontendDemoEntry parse(String name, int quantity, LocalDate from, LocalDate to) {
        Set<ConstraintViolation<FrontendDemoEntry>> violations = validate(name, quantity, from, to);
        return violations.isEmpty()
            ? new FrontendDemoEntry(name, quantity, from, to)
            : new ParsedFrontendDemoEntry.Invalid(violations);
    }

    private static Set<ConstraintViolation<FrontendDemoEntry>> validate(String name, int quantity, LocalDate from, LocalDate to) {
        return validateParameters(CANONICAL_CONSTRUCTOR, name, quantity, from, to);
    }
}
