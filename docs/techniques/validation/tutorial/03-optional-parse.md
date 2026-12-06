# Step 3: `Optional` parse

## Where you are

`FruitDelivery` is a record whose compact constructor throws on invalid input, and the core only
takes `FruitDelivery` ([step 2](02-throwing-constructor.md)). The Kafka Receiver calls the
constructor.

## The problem

An invalid message makes the constructor throw inside the Kafka consumer, and the exception stops
the channel. The Receiver needs to *ask* whether the input is valid, without an exception.

## The change

Move the check into a helper, and add a static factory method that returns an `Optional` instead
of throwing:

```java
import java.util.Optional;

public record FruitDelivery(String productName, int quantity) {

    static final int MAX_QUANTITY = 10_000;

    /**
     * @deprecated Use {@link #parse(String, int)} instead, which returns an
     * {@link Optional} rather than throwing on invalid input.
     */
    @Deprecated
    public FruitDelivery {
        if (!isValid(productName, quantity)) {
            throw new IllegalArgumentException("invalid delivery: " + productName + ", " + quantity);
        }
    }

    public static Optional<FruitDelivery> parse(String productName, int quantity) {
        return isValid(productName, quantity)
            ? Optional.of(new FruitDelivery(productName, quantity))
            : Optional.empty();
    }

    private static boolean isValid(String productName, int quantity) {
        return productName != null && !productName.isBlank()
            && quantity > 0 && quantity <= MAX_QUANTITY;
    }
}
```

The Receiver uses `parse()` and simply does nothing with an empty result:

```java
@Incoming("fruit-deliveries")
public void receive(RawFruitDelivery message) {
    FruitDelivery.parse(message.productName(), message.quantity())
        .ifPresent(inventoryHandler::updateFruitAmount);
}
```

The constructor still throws, so the guarantee from step 2 holds: there is still no invalid
`FruitDelivery`. `parse()` checks first and calls the constructor only when it can't fail.

`@Deprecated` is a signal to other developers: "don't call the constructor with untrusted input,
call `parse()`". Nothing about the constructor is really deprecated; it is misused as a warning.

> **Detour: hiding the constructor behind an interface.** A first attempt tried to make the
> constructor unreachable instead of deprecated. `FruitDelivery` became an interface with a static
> `parse()`, and the record implementing it, `FruitDeliveryImpl`, was package-private:
>
> ```java
> @JsonDeserialize(as = FruitDeliveryImpl.class)
> public interface FruitDelivery {
>     int quantity();
>
>     static Optional<FruitDelivery> parse(int quantity) {
>         return FruitDeliveryImpl.isValid(quantity)
>             ? Optional.of(new FruitDeliveryImpl(quantity))
>             : Optional.empty();
>     }
> }
>
> // package-private: the only way to get an instance from outside is FruitDelivery.parse(...)
> record FruitDeliveryImpl(int quantity) implements FruitDelivery { ... }
> ```
>
> It works, but it doubles the number of types for every domain value, and the core suddenly needs
> a Jackson annotation so that the interface can still be deserialized. Java doesn't let a public
> record have a private canonical constructor, so there is no cheaper way to hide it. It went back
> to the plain record the same day.

## What you gained

- **The Receiver no longer throws on invalid input.** An invalid delivery is skipped, and the next
  message is processed.
- **The core is unchanged.** It still takes `FruitDelivery`, still with the full guarantee.
- **The decision is visible in the Receiver.** "Parse, then hand over what is valid" is one line.

## What is still wrong

- **The reason is lost.** `Optional.empty()` says *that* the input was invalid, not *why*. A blank
  name and a negative quantity look the same.
- **The message disappears silently.** Nothing is logged. When a supplier complains that a
  delivery never showed up in the stock, nobody can tell what happened.
- **`@Deprecated` is only a hint.** It produces a compiler warning, and a warning doesn't fail the
  build. A Receiver that calls `new FruitDelivery(...)` still compiles.

The next step replaces `Optional` with a result type that carries the reasons. The `@Deprecated`
hint is replaced in [step 6](06-enforcing-parse.md).

---

← [Step 2](02-throwing-constructor.md) · [Overview](README.md) · [Step 4](04-sealed-parse-result.md) →
