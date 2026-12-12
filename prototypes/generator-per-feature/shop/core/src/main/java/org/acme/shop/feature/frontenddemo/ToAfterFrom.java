package org.acme.shop.feature.frontenddemo;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraintvalidation.SupportedValidationTarget;
import jakarta.validation.constraintvalidation.ValidationTarget;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;

/**
 * A Domain constraint across two fields of {@link FrontendDemoEntry}'s constructor: {@code to} is after
 * {@code from}. It depends on the values alone, so it belongs to the domain value, but no single input can show it:
 * the browser does not check it, and the violation names {@code to}, so the form shows it there. A missing date is
 * left to {@code @NotNull}.
 */
@Target(ElementType.CONSTRUCTOR)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ToAfterFrom.Validator.class)
public @interface ToAfterFrom {

    String message() default "must be after from";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Checks the parameters (name, quantity, from, to); reports the violation at {@code to}, parameter 3. */
    @SupportedValidationTarget(ValidationTarget.PARAMETERS)
    class Validator implements ConstraintValidator<ToAfterFrom, Object[]> {

        private static final int FROM = 2;
        private static final int TO = 3;

        @Override
        public boolean isValid(Object[] parameters, ConstraintValidatorContext context) {
            if (!(parameters[FROM] instanceof LocalDate from) || !(parameters[TO] instanceof LocalDate to) || to.isAfter(from)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addParameterNode(TO)
                .addConstraintViolation();
            return false;
        }
    }
}
