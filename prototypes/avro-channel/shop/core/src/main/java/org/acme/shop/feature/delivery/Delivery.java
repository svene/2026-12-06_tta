package org.acme.shop.feature.delivery;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

import java.lang.reflect.Constructor;
import java.util.Set;

import static org.acme.shop.cross.validation.ConstructorValidation.declaredConstructor;
import static org.acme.shop.cross.validation.ConstructorValidation.validateParameters;

/**
 * PROTOTYPE (Avro channel): a supplier's delivery of a product. The domain value of the Avro channel "deliveries";
 * the Avro schema says "int", only this record says "at least 1".
 */
public record Delivery(@NotBlank String productName, @Positive int quantity) implements ParsedDelivery {

    private static final Constructor<Delivery> CANONICAL_CONSTRUCTOR = declaredConstructor(Delivery.class, String.class, int.class);

    /** For trusted data only: throws {@link IllegalArgumentException} on a violation. */
    public Delivery {
        Set<ConstraintViolation<Delivery>> violations = validate(productName, quantity);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
    }

    public static ParsedDelivery parse(String productName, int quantity) {
        Set<ConstraintViolation<Delivery>> violations = validate(productName, quantity);
        return violations.isEmpty()
            ? new Delivery(productName, quantity)
            : new ParsedDelivery.Invalid(violations);
    }

    private static Set<ConstraintViolation<Delivery>> validate(String productName, int quantity) {
        return validateParameters(CANONICAL_CONSTRUCTOR, productName, quantity);
    }
}
