# Step 4: A sealed parse result

## Where you are

`FruitDelivery.parse()` returns an `Optional<FruitDelivery>`, and the Receiver passes a present
value to the core ([step 3](03-optional-parse.md)).

## The problem

The supplier sends `{"productName": "Apple", "quantity": -5}`. The Receiver gets `Optional.empty()`
and does nothing. Nobody learns that a message was dropped, or why.

What you need is a result with two cases: *the valid delivery* or *the reasons it is invalid*. Java
has a type for "one of a fixed set of cases": a **sealed interface**, together with a `switch`
that the compiler checks for completeness.

## The change

A sealed interface `ParsedFruitDelivery` with exactly two implementations: `FruitDelivery` itself,
and an `Invalid` record holding the error messages.

```java
import java.util.List;

/**
 * No separate "Valid" wrapper is needed: FruitDelivery's own constructor already throws on invalid
 * input, so any FruitDelivery instance that exists is valid by construction. Only the failure case
 * needs a dedicated type to carry the errors.
 */
public sealed interface ParsedFruitDelivery permits FruitDelivery, ParsedFruitDelivery.Invalid {
    record Invalid(List<String> errors) implements ParsedFruitDelivery {}
}
```

`FruitDelivery` implements it, and `parse()` returns it:

```java
import java.util.ArrayList;
import java.util.List;

public record FruitDelivery(String productName, int quantity) implements ParsedFruitDelivery {

    static final int MAX_QUANTITY = 10_000;

    public FruitDelivery {
        List<String> errors = validate(productName, quantity);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(errors.getFirst());
        }
    }

    public static ParsedFruitDelivery parse(String productName, int quantity) {
        List<String> errors = validate(productName, quantity);
        return errors.isEmpty()
            ? new FruitDelivery(productName, quantity)
            : new ParsedFruitDelivery.Invalid(errors);
    }

    private static List<String> validate(String productName, int quantity) {
        var errors = new ArrayList<String>();
        if (productName == null || productName.isBlank()) {
            errors.add("productName must not be blank");
        }
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            errors.add("quantity %d out of range [1, %d]".formatted(quantity, MAX_QUANTITY));
        }
        return errors;
    }
}
```

`validate()` now collects *all* errors, and both the constructor and `parse()` use it, so they
can't disagree.

The Receiver `switch`es over the result. Because the interface is sealed, the compiler knows these
two cases are all there is: no `default` branch, and if a third case is ever added, every `switch`
stops compiling until it handles it.

```java
@Incoming("fruit-deliveries")
public void receive(RawFruitDelivery message) {
    switch (FruitDelivery.parse(message.productName(), message.quantity())) {
        case ParsedFruitDelivery.Invalid invalid -> auditLog.log("FruitDeliveryReceiver: INVALID",
            "%s, %d: %s".formatted(message.productName(), message.quantity(), String.join(", ", invalid.errors())));
        case FruitDelivery fruitDelivery -> inventoryHandler.updateFruitAmount(fruitDelivery);
    }
}
```

This is the idea behind the phrase **"parse, don't validate"**: instead of a `boolean isValid()`
whose answer the caller can ignore, the check *returns a different type* depending on the outcome.
The only way to get a `FruitDelivery` out of the result is the branch where it is valid.

> **Detour: a `Valid` wrapper.** A first version had a record for each case:
> `ValidFruitDelivery(FruitDelivery fruitDelivery)` and `InvalidFruitDelivery(...)`. The wrapper
> promised "this delivery is valid", which the record already guarantees through its constructor.
> It was dropped the same day, and `FruitDelivery` itself be the valid case. A generic
> `Parsed<T>` with `Valid<T>`/`Invalid<T>`, shared by all commodities, didn't work either: anyone
> could call `new Parsed.Valid<>(somethingUnchecked)`. Details:
> [Validation, "Trade-offs"](../README.md#trade-offs)
> and ["Why no `Valid` wrapper type"](../README.md#rejected-alternatives).

> **Detour: why `ParsedFruitDelivery` is its own file.** It would be neater to nest the interface
> inside the record, `record FruitDelivery(...) implements FruitDelivery.Parsed`. javac rejects
> that as *cyclic inheritance*: a type can't implement its own member type. So the interface is a
> top-level sibling, and `Invalid` is nested in it (which is fine the other way round). See
> [Validation, "Rejected alternatives"](../README.md#rejected-alternatives).

## What you gained

- **The reasons travel with the result.** The audit log now shows
  `FruitDeliveryReceiver: INVALID — Apple, -5: quantity -5 out of range [1, 10000]`.
- **The compiler checks the handling.** A `switch` that forgets the `Invalid` case doesn't
  compile.
- **The Receiver decides what "invalid" means for its boundary.** For Kafka: log and keep
  consuming. Nobody is waiting for an answer, so there is nobody to reject the message to. The
  HTTP Receivers in Part 2 make a different choice with the same result type. See
  [Validation, "Each boundary decides the invalid branch"](../README.md#each-boundary-decides-the-invalid-branch).

## What is still wrong

`validate()` still has the form of [Hand-written validation](../../../../GLOSSARY.md#validation): an `if` and a message string per rule. With seven commodities and
two kinds of record each (deliveries and orders), that is fourteen copies of the same checks, and
the rules are buried in code instead of being visible on the record's components. The next step
declares them as annotations.

---

← [Step 3](03-optional-parse.md) · [Overview](README.md) · [Step 5](05-bean-validation.md) →
