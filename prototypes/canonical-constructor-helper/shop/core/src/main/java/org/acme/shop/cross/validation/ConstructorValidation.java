package org.acme.shop.cross.validation;

// Provenance: svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech@b2f8493 core/.../cross/validation/ConstructorValidation.java; owned by this project from here on.

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.metadata.ConstructorDescriptor;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Set;

/**
 * Shared plumbing for the validated domain records (see the "Input validation" link in README.md): each record
 * validates candidate arguments against the parameter constraints of one of its own constructors,
 * without invoking it.
 */
public final class ConstructorValidation {

	/** One validator for all records: building a {@code ValidatorFactory} is expensive, and a {@code Validator} is thread-safe. */
	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

	private ConstructorValidation() {}

	/** Looks up a declared constructor by its parameter types; a missing one is a programming error. */
	public static <T> Constructor<T> declaredConstructor(Class<T> type, Class<?>... parameterTypes) {
		try {
			return type.getDeclaredConstructor(parameterTypes);
		} catch (NoSuchMethodException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Validates {@code args} against {@code constructor}'s parameter constraints, without invoking it. */
	public static <T> Set<ConstraintViolation<T>> validateParameters(Constructor<T> constructor, Object... args) {
		return VALIDATOR.forExecutables().validateConstructorParameters(constructor, args);
	}

	/** The parameter constraints of {@code constructor}; null if it has none. */
	public static ConstructorDescriptor describe(Constructor<?> constructor) {
		return VALIDATOR.getConstraintsForClass(constructor.getDeclaringClass())
			.getConstraintsForConstructor(constructor.getParameterTypes());
	}

	// ---- PROTOTYPE tta#58: derive the constructors from the record, no per-record constants ----

	/** The canonical constructor of each record, found once from its components. */
	private static final ClassValue<Constructor<?>> CANONICAL = new ClassValue<>() {
		@Override
		protected Constructor<?> computeValue(Class<?> type) {
			RecordComponent[] components = type.getRecordComponents();
			if (components == null) {
				throw new IllegalArgumentException(type.getName() + " is not a record");
			}
			return declaredConstructor(type, Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new));
		}
	};

	/** The text constructor of each record: same arity as the canonical one, every parameter a String. */
	private static final ClassValue<Constructor<?>> TEXT = new ClassValue<>() {
		@Override
		protected Constructor<?> computeValue(Class<?> type) {
			int arity = type.getRecordComponents().length;
			Class<?>[] strings = new Class<?>[arity];
			Arrays.fill(strings, String.class);
			return declaredConstructor(type, strings);
		}
	};

	/** Validates {@code args} against the canonical constructor of {@code type}, without invoking it. */
	@SuppressWarnings("unchecked")
	public static <T extends Record> Set<ConstraintViolation<T>> validate(Class<T> type, Object... args) {
		return validateParameters((Constructor<T>) CANONICAL.get(type), args);
	}

	/** Validates text {@code args} against the all-String constructor of {@code type}, without invoking it. */
	@SuppressWarnings("unchecked")
	public static <T extends Record> Set<ConstraintViolation<T>> validateText(Class<T> type, String... args) {
		return validateParameters((Constructor<T>) TEXT.get(type), (Object[]) args);
	}

	/** For the compact constructor: throws {@link IllegalArgumentException} with the first violation's message. */
	public static <T extends Record> void requireValid(Class<T> type, Object... args) {
		Set<ConstraintViolation<T>> violations = validate(type, args);
		if (!violations.isEmpty()) {
			throw new IllegalArgumentException(violations.iterator().next().getMessage());
		}
	}
}
