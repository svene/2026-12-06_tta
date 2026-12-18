package org.acme.shop.feature.order;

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
 * {@code Order} exists only if they hold. Untrusted input goes through {@link #parse(String, int)} or
 * {@link #parse(String, String)}, which return either an {@code Order} or a {@link ParsedOrder.Invalid};
 * {@code ValidationArchitectureTest} stops inbound modules from calling the constructor.
 */
public record Order(@NotBlank String item, @Positive int quantity) implements ParsedOrder {

    private static final Constructor<Order> CANONICAL_CONSTRUCTOR = declaredConstructor(Order.class, String.class, int.class);
    private static final Constructor<Order> TEXT_CONSTRUCTOR = declaredConstructor(Order.class, String.class, String.class);

    /** For trusted data only: throws {@link IllegalArgumentException} on a violation. */
    public Order {
        Set<ConstraintViolation<Order>> violations = validate(item, quantity);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
    }

    /**
     * Never invoked: it only exists so Bean Validation can check text input against its parameter constraints
     * (see {@link #parse(String, String)}). Records require it to delegate to the canonical one. A blank quantity
     * passes {@code @Pattern} on purpose, so it is reported only as "must not be blank".
     */
    private Order(@NotBlank String item,
                  @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String quantity) {
        this(item, Integer.parseInt(quantity.trim()));
    }

    /**
     * For text input, e.g. a form field or a JSON string: checks that {@code quantity} is a number (at most 9 digits,
     * so it always fits an {@code int}), then applies the same constraints as {@link #parse(String, int)}.
     */
    public static ParsedOrder parse(String item, String quantity) {
        Set<ConstraintViolation<Order>> violations = validateParameters(TEXT_CONSTRUCTOR, item, quantity);
        return violations.isEmpty()
            ? parse(item, Integer.parseInt(quantity.trim()))
            : new ParsedOrder.Invalid(violations);
    }

    public static ParsedOrder parse(String item, int quantity) {
        Set<ConstraintViolation<Order>> violations = validate(item, quantity);
        return violations.isEmpty()
            ? new Order(item, quantity)
            : new ParsedOrder.Invalid(violations);
    }

    private static Set<ConstraintViolation<Order>> validate(String item, int quantity) {
        return validateParameters(CANONICAL_CONSTRUCTOR, item, quantity);
    }
}
