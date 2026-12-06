# Step 2: A throwing constructor

## Where you are

The Receiver passes `productName` and `quantity` as primitives into the core, and nothing checks
them ([step 1](01-no-validation.md)).

## The problem

`InventoryHandler.updateFruitAmount(String, int)` can't tell a valid delivery from an invalid one.
A check in the Handler would have to be repeated in every method that takes these values.

## The change

Introduce a domain type in the core whose constructor refuses invalid values. A record's *compact
constructor* runs before the fields are assigned, so it is the natural place:

```java
public record FruitDelivery(String productName, int quantity) {

    static final int MAX_QUANTITY = 10_000;

    public FruitDelivery {
        if (productName == null || productName.isBlank()) {
            throw new IllegalArgumentException("productName must not be blank");
        }
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw new IllegalArgumentException("quantity out of range: " + quantity);
        }
    }
}
```

The core now takes the type instead of the primitives:

```java
// before
public void updateFruitAmount(String productName, int quantity) { ... }

// after
public void updateFruitAmount(FruitDelivery fruitDelivery) {
    inventoryRepository.addAmount(fruitDelivery.productName(), ProductType.FRUIT, fruitDelivery.quantity());
}
```

And the Receiver builds it:

```java
@Incoming("fruit-deliveries")
public void receive(RawFruitDelivery message) {
    inventoryHandler.updateFruitAmount(new FruitDelivery(message.productName(), message.quantity()));
}
```

Note that `RawFruitDelivery` stays. It describes the *wire format*: whatever the supplier sends.
`FruitDelivery` describes the *domain*: what the core accepts. Keeping them apart is what makes the
next steps possible.

## What you gained

- **No invalid `FruitDelivery` can exist.** Every instance went through the constructor, so every
  instance is valid. This holds everywhere: in the Handler, in the Service, in a test.
- **The check is in one place.** A new use case that takes a `FruitDelivery` gets the guarantee
  for free.
- **The signature documents the rule.** `updateFruitAmount(FruitDelivery)` can't be called with a
  negative quantity, and the compiler enforces that.

## What is still wrong

The Receiver is a Kafka consumer. When the constructor throws, the exception travels up into the
messaging framework, and what happens next depends on its failure strategy. With the defaults, the
channel stops: no further deliveries are processed until the application is restarted, and after
the restart the same message fails again.

An invalid delivery is not an error in your code. It is a normal event that the Receiver should
handle: log it and carry on with the next message. An exception is the wrong way to report it. The
next step gives the Receiver a way in that doesn't throw.

---

← [Step 1](01-no-validation.md) · [Overview](README.md) · [Step 3](03-optional-parse.md) →
