# Step 1: No validation

## Where you are

A supplier announces a fruit delivery on the Kafka topic `fruit-deliveries`:

```json
{"productName": "Apple", "quantity": 120}
```

The inbound adapter reads the message into a record that mirrors the JSON, and passes its two
fields straight into the core:

```java
public record RawFruitDelivery(String productName, int quantity) {}
```

```java
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.reactive.messaging.Incoming;

@ApplicationScoped
public class FruitDeliveryReceiver {

    @Inject
    InventoryHandler inventoryHandler;

    @Incoming("fruit-deliveries")
    public void receive(RawFruitDelivery message) {
        inventoryHandler.updateFruitAmount(message.productName(), message.quantity());
    }
}
```

The use case in the core adds the quantity to the stock:

```java
@ApplicationScoped
public class InventoryHandler {

    @Inject
    InventoryRepositorySPI inventoryRepository;

    public void updateFruitAmount(String productName, int quantity) {
        inventoryRepository.addAmount(productName, ProductType.FRUIT, quantity);
    }
}
```

This is short, and it works for every message a well-behaved supplier sends.

## The problem

Nothing checks anything. These messages all reach the database:

```json
{"productName": "Apple", "quantity": -5}
{"productName": "",      "quantity": 120}
{"productName": "Apple", "quantity": 2000000000}
```

The first one *reduces* the stock by 5, although nobody bought anything. The second one creates a
product without a name. The third one is almost certainly a typo, and stock arithmetic on it can
overflow later.

Where would a check go? The obvious answer is "in the Handler":

```java
public void updateFruitAmount(String productName, int quantity) {
    if (quantity <= 0) throw new IllegalArgumentException("quantity must be positive");
    ...
}
```

That fixes this one method. But the core has many methods that take a `String productName, int
quantity`, and each of them would need the same check, and nothing reminds the next developer to
add it. The signature `(String, int)` says nothing about what is allowed.

## What you gain by looking closer

The real problem is the type. `int quantity` accepts four billion values, and only ten thousand of
them make sense for a delivery. As long as the core takes primitives, every method has to distrust
its arguments.

## What is still wrong

Everything. The next step gives the core a type that can't hold an invalid delivery.

---

[Overview](README.md) · [Step 2](02-throwing-constructor.md) →
