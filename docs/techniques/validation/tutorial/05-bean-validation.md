# Step 5: Bean Validation

## Where you are

`FruitDelivery.parse()` returns a sealed `ParsedFruitDelivery`: either the valid `FruitDelivery` or
an `Invalid` with a list of error strings. A `validate()` in the style of Hand-written validation produces them
([step 4](04-sealed-parse-result.md)).

## The problem

Every rule is an `if` plus a message, repeated in every domain record. The rules aren't visible
where a reader looks first, on the record's components. And `List<String>` throws away everything
but the text: which property failed, and with which value.

Jakarta Bean Validation solves both: constraints are annotations on the components, and a
violation is a `ConstraintViolation` object with a property path, a message and the invalid value.

## The change, first version: `validateValue`

Add the Hibernate Validator extension to the module that holds the domain records:

```xml
<dependency>
    <groupId>io.quarkus</groupId>
    <artifactId>quarkus-hibernate-validator</artifactId>
</dependency>
```

Annotate the components, and let `validate()` ask the `Validator`:

```java
public record FruitDelivery(@NotBlank String productName, @Min(1) @Max(MAX_QUANTITY) int quantity)
        implements ParsedFruitDelivery {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private static Set<ConstraintViolation<FruitDelivery>> validate(String productName, int quantity) {
        return Stream.concat(
                VALIDATOR.validateValue(FruitDelivery.class, "productName", productName).stream(),
                VALIDATOR.validateValue(FruitDelivery.class, "quantity", quantity).stream())
            .collect(Collectors.toSet());
    }
    ...
}
```

(A `Validator` in a static field is fine on the JVM. The shared class below replaces it.)

Why not simply `VALIDATOR.validate(fruitDelivery)`? Because that needs an instance, and the
constructor throws before an invalid instance can exist. `validateValue` checks one value against
the constraints of one *named* property, without an instance.

`Invalid` now keeps the violations themselves:

```java
public sealed interface ParsedFruitDelivery permits FruitDelivery, ParsedFruitDelivery.Invalid {
    record Invalid(Set<ConstraintViolation<FruitDelivery>> violations) implements ParsedFruitDelivery {}
}
```

The Receiver turns them into text only where it logs them:

```java
case ParsedFruitDelivery.Invalid invalid -> {
    String errors = invalid.violations().stream()
        .map(ConstraintViolation::getMessage)
        .collect(Collectors.joining(", "));
    auditLog.log("FruitDeliveryReceiver: INVALID",
        "%s, %d: %s".formatted(message.productName(), message.quantity(), errors));
}
```

## What is still wrong with the first version

Look at `validate()` again: `"productName"` and `"quantity"` are strings that repeat the record's
component names. Add a third constrained component and forget to add a third `validateValue` call,
and the new constraint is silently never checked, although the annotation is right there.

## The change, second version: `validateConstructorParameters`

Bean Validation can validate the *arguments of a constructor* against the constraints on its
parameters, again without calling it. A record's canonical constructor has exactly the record's
components as parameters, annotations included, so one call covers all of them:

```java
import java.lang.reflect.Constructor;

public record FruitDelivery(@NotBlank String productName, @Min(1) @Max(MAX_QUANTITY) int quantity)
        implements ParsedFruitDelivery {

    static final int MAX_QUANTITY = 10_000;

    private static final Constructor<FruitDelivery> CANONICAL_CONSTRUCTOR =
        declaredConstructor(FruitDelivery.class, String.class, int.class);

    public FruitDelivery {
        Set<ConstraintViolation<FruitDelivery>> violations = validate(productName, quantity);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
    }

    public static ParsedFruitDelivery parse(String productName, int quantity) {
        Set<ConstraintViolation<FruitDelivery>> violations = validate(productName, quantity);
        return violations.isEmpty()
            ? new FruitDelivery(productName, quantity)
            : new ParsedFruitDelivery.Invalid(violations);
    }

    private static Set<ConstraintViolation<FruitDelivery>> validate(String productName, int quantity) {
        return validateParameters(CANONICAL_CONSTRUCTOR, productName, quantity);
    }
}
```

There is no property name left to keep in sync. The two helpers live in one small class that every
domain record shares, so the `Validator` is built only once (building a `ValidatorFactory` is
expensive, and a `Validator` is thread-safe):

```java
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

import java.lang.reflect.Constructor;
import java.util.Set;

public final class ConstructorValidation {

    private static volatile Validator validator;

    private ConstructorValidation() {}

    /** Created on first use. Two threads may both create one; either is fine. */
    private static Validator validator() {
        Validator v = validator;
        if (v == null) {
            v = Validation.buildDefaultValidatorFactory().getValidator();
            validator = v;
        }
        return v;
    }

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
        return validator().forExecutables().validateConstructorParameters(constructor, args);
    }
}
```

Three details that are easy to miss:

- **Compile with `-parameters`.** Without it, the property path of a violation is `arg0`/`arg1`
  instead of `productName`/`quantity`. In Maven, that is `<parameters>true</parameters>` in the
  `maven-compiler-plugin` configuration (Quarkus project templates have it already).
- **Create the `Validator` on first use, not in a static initializer.** A GraalVM native image runs
  static initializers while it is built, before Quarkus starts. A static `VALIDATOR` would keep
  Hibernate Validator's plain factory there, and every constraint would fail with `HV000064`.
- **Look up the constructor by its parameter types.** A first version used
  `getDeclaredConstructors()[0]`. That works while the record has one constructor, but the order of
  that array isn't guaranteed, and [step 12](12-html-form-text.md) adds a second one.

> **Detour: why not `@Valid` on the consumer method?** Quarkus validates `@Valid` parameters of
> REST methods automatically, so `public void receive(@Valid RawFruitDelivery message)` looks
> tempting. It does nothing on a reactive-messaging `@Incoming` method: Bean Validation isn't wired
> up there. And even where it works, it would put the constraints on the wire-format record instead
> of the domain record, which is the duplication [step 9](09-http-declarative-valid.md) runs into.
> See [Validation, "Rejected alternatives"](../README.md#rejected-alternatives).

## What you gained

- **The rules are declared once, where they are read.** `@NotBlank String productName, @Min(1)
  @Max(10_000) int quantity` is the whole specification.
- **Nothing to keep in sync.** The constructor, `parse()` and the error messages are all driven by
  the same annotations. More on the reasoning:
  [Validation with Quarkus, "The shared plumbing"](../quarkus.md#the-shared-plumbing).
- **Richer errors.** `Invalid` carries `ConstraintViolation`s; each Receiver formats them as it
  needs.

## What is still wrong

The constructor still carries `@Deprecated` from [step 3](03-optional-parse.md), as a reminder to
call `parse()` with untrusted input. A reminder doesn't fail the build. The next step turns it into
a rule that does.

---

← [Step 4](04-sealed-parse-result.md) · [Overview](README.md) · [Step 6](06-enforcing-parse.md) →
