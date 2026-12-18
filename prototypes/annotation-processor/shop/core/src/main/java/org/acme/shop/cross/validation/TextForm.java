package org.acme.shop.cross.validation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * PROTOTYPE (tta#59). Marks the private constructor that carries the constraints for text input, one {@code String}
 * per component, in component order. The validation-processor then generates {@code parse(String...)}.
 */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.CONSTRUCTOR)
public @interface TextForm {
}
