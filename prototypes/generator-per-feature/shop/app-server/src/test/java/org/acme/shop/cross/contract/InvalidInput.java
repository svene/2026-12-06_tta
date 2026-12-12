package org.acme.shop.cross.contract;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * An Invalid-input test: it sends input the spec forbids, on purpose (a missing field, a wrong type, an unknown path).
 * {@link ContractFilter} does not validate its requests, and does not count its exchanges as undocumented; a response
 * to a documented operation and status is still validated.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface InvalidInput {
}
