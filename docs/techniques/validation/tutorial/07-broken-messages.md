# Step 7: Broken messages

## Where you are

The Kafka Receiver parses every `RawFruitDelivery` into a sealed result, logs an `Invalid` and
carries on ([step 4](04-sealed-parse-result.md)). An architecture test makes sure inbound adapters
use `parse()` ([step 6](06-enforcing-parse.md)).

The message is turned into a `RawFruitDelivery` by a Jackson-based deserializer, configured on the
channel:

```java
import io.quarkus.kafka.client.serialization.ObjectMapperDeserializer;

public class DeliveryMessageDeserializer extends ObjectMapperDeserializer<RawFruitDelivery> {
    public DeliveryMessageDeserializer() { super(RawFruitDelivery.class); }
}
```

```properties
mp.messaging.incoming.fruit-deliveries.topic=fruit-deliveries
mp.messaging.incoming.fruit-deliveries.value.deserializer=org.svenehrke.triptychdemo.feature.fruit.DeliveryMessageDeserializer
```

## The problem

`parse()` handles values that are *wrong*. Some messages don't even have values:

```text
{"productName": "Apple", "quantity": 1      ← not valid JSON
{"productName": "Apple", "quantity": "abc"} ← wrong type for an int
<no value at all>                           ← a tombstone: a record with a key and a null value
```

The first two fail in the deserializer, before the Receiver runs. The third arrives in the
Receiver as `message == null`, and `message.productName()` throws a `NullPointerException`.

Send each of them to a test topic to see what happens. With the default configuration, every
one of them **stops the channel**: SmallRye cancels the consumer, and no later fruit delivery is
processed until the application restarts. After the restart, the consumer reads the same record
again (its offset was never committed) and stops again. Such a record is called a *poison pill*.

This is a different kind of bad input from step 4's. An `Invalid` delivery was read fine; it just
isn't acceptable, so you log it and move on. A broken message can't be read at all. Logging it
isn't enough, because someone has to look at the payload, fix the sender, and maybe send the
delivery again. Skipping it loses it. Stopping blocks everything behind it.

## The change

The standard answer is a **dead-letter topic** (DLQ): the broken record is copied to a separate
topic, with the reason in a header, and the consumer moves on. The record is kept and can be
replayed after the cause is fixed.

SmallRye Reactive Messaging has this built in. Per channel:

```properties
mp.messaging.incoming.fruit-deliveries.fail-on-deserialization-failure=false
mp.messaging.incoming.fruit-deliveries.failure-strategy=dead-letter-queue
mp.messaging.incoming.fruit-deliveries.dead-letter-queue.topic=fruit-deliveries-dlq
mp.messaging.incoming.fruit-deliveries.dead-letter-queue.value.serializer=io.quarkus.kafka.client.serialization.ObjectMapperSerializer
```

- `fail-on-deserialization-failure=false` together with the DLQ strategy: a record the
  deserializer can't read goes to the DLQ **with its original bytes**. The Receiver never sees it.
- `failure-strategy=dead-letter-queue`: when the Receiver throws, the message is nacked and goes
  to the DLQ. The exception message becomes the `dead-letter-reason` header.
- `dead-letter-queue.value.serializer` must be set explicitly. Otherwise SmallRye derives a
  serializer class name from the deserializer's name (`…DeliveryMessageSerializer`), which doesn't
  exist.

That leaves the tombstone, which the deserializer accepts as `null`. The Receiver rejects it before
parsing, by throwing:

```java
@Incoming("fruit-deliveries")
public void receive(RawFruitDelivery message) {
    rejectUnprocessable(message);
    switch (FruitDelivery.parse(message.productName(), message.quantity())) {
        case ParsedFruitDelivery.Invalid invalid -> ...;   // log, carry on
        case FruitDelivery fruitDelivery -> inventoryHandler.updateFruitAmount(fruitDelivery);
    }
}

// Throwing nacks the message, which sends it to the dead-letter topic (failure-strategy=dead-letter-queue).
// Undeserializable messages never get here: SmallRye sends those to the DLQ directly.
private static void rejectUnprocessable(RawFruitDelivery message) {
    if (message == null) {
        throw new IllegalArgumentException("null payload (tombstone)");
    }
}
```

For a message with a list (the demo's cashpoint purchases carry `"items": [...]`), the same check also
rejects `"items": null` and `null` entries in the list: the structure is broken, so `parse()` has
nothing sensible to work on.

Note what is *not* thrown: an `Invalid` delivery. It still goes through the `switch` and is logged.
Throwing is reserved for messages that can't be processed at all.

## What you gained

- **No more poison pills.** A broken record goes to `fruit-deliveries-dlq`, and the next valid
  delivery is processed as usual. An integration test sends each broken case to a test topic,
  checks the DLQ record's value and headers, and then checks that a valid message still gets
  through.
- **Nothing is lost.** The DLQ keeps the payload and the reason. How to replay records, and why a
  DLQ rather than stopping or skipping, is in
  [Kafka, "Unprocessable and invalid messages"](../../../technologies/kafka/README.md#unprocessable-and-invalid-messages).
- **Two kinds of bad message, two reactions:** *invalid* → log and skip; *unprocessable* → DLQ.

## What is still wrong

`failure-strategy=dead-letter-queue` sends **every** exception to the DLQ, not just yours. Suppose
the database is down for a minute. Each delivery that arrives in that minute fails in
`updateFruitAmount`, and each one ends up in the DLQ, although nothing is wrong with any of them.
After the outage someone has to replay all of them by hand. The next step tells these failures
apart.

---

← [Step 6](06-enforcing-parse.md) · [Overview](README.md) · [Step 8](08-transient-failures.md) →
