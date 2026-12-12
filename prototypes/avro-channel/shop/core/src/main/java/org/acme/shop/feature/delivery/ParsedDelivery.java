package org.acme.shop.feature.delivery;

import jakarta.validation.ConstraintViolation;

import java.util.Set;

/** PROTOTYPE (Avro channel): the result of {@link Delivery#parse}. */
public sealed interface ParsedDelivery permits Delivery, ParsedDelivery.Invalid {

    record Invalid(Set<ConstraintViolation<Delivery>> violations) implements ParsedDelivery {
    }
}
