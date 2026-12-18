package org.acme.shop.cross.validation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * PROTOTYPE (tta#59). Marks a record as a domain value: the validation-processor generates its sealed
 * {@code ParsedXxx} (with the static {@code parse(...)} methods) and a package-private {@code XxxConstraints}.
 */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
public @interface DomainValue {
}
