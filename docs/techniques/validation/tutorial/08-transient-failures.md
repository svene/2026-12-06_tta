# Step 8: Transient failures

## Where you are

Broken messages go to a dead-letter topic: SmallRye routes records it can't deserialize there, and
the Receiver throws for a tombstone ([step 7](07-broken-messages.md)). Invalid deliveries are
logged and skipped ([step 4](04-sealed-parse-result.md)).

## The problem

`failure-strategy=dead-letter-queue` can't tell *why* the Receiver threw. A tombstone and a
database outage look the same to it. During an outage, every delivery fails in the Handler, and
every one of them lands in the DLQ. They are all fine; they just arrived at the wrong moment.

The two failures need opposite reactions:

| Failure | Will a retry help? | Right reaction |
|---|---|---|
| The record is broken (tombstone, invalid JSON) | Never: it fails the same way every time | Set it aside (DLQ), move on |
| Something outside the record is broken (database down) | Probably, once it is back | Retry; don't move on |

Why not move on after a transient failure? Because the *next* record would fail for the same
reason, and so would the one after it. Moving on only means more records to replay later.

## The change

**1. A dedicated exception for "this record can never be processed".** It makes the decision
explicit at the place where it is made:

```java
/**
 * Thrown by a receiver for a message that can never be processed, however often it is retried
 * (tombstone, broken structure). Every other exception is treated as transient.
 */
public class UnprocessableMessageException extends RuntimeException {
    public UnprocessableMessageException(String message) {
        super(message);
    }
}
```

```java
private static void rejectUnprocessable(RawFruitDelivery message) {
    if (message == null) {
        throw new UnprocessableMessageException("null payload (tombstone)");
    }
}
```

**2. Retry in place.** MicroProfile Fault Tolerance (`quarkus-smallrye-fault-tolerance`) retries
the method on any exception, except the one that a retry can't fix:

```java
import org.eclipse.microprofile.faulttolerance.Retry;

@Incoming("fruit-deliveries")
@Retry(maxRetries = 3, delay = 1, delayUnit = ChronoUnit.SECONDS, abortOn = UnprocessableMessageException.class)
public void receive(RawFruitDelivery message) {
    logReceived(message);
    validated(message).ifPresent(inventoryHandler::updateFruitAmount);
}
```

A retry runs the whole method again, so anything it logs before the failure can appear more than
once. That is acceptable for an audit log entry like "received"; it would not be for a side effect
that isn't idempotent.

**3. If the retries don't help, stop without committing.** SmallRye decides the failure strategy
per channel, not per exception, so a small custom strategy delegates to SmallRye's own two
handlers:

```java
import io.smallrye.common.annotation.Identifier;
import io.smallrye.reactive.messaging.kafka.fault.KafkaDeadLetterQueue;
import io.smallrye.reactive.messaging.kafka.fault.KafkaFailureHandler;
import org.apache.kafka.common.errors.RecordDeserializationException;

public class DeadLetterOrFailStop extends KafkaDeadLetterQueue {

    public static final String STRATEGY = "dead-letter-or-fail-stop";

    private final KafkaFailureHandler deadLetter;
    private final KafkaFailureHandler failStop;

    DeadLetterOrFailStop(String channel, KafkaFailureHandler deadLetter, KafkaFailureHandler failStop) {
        super(channel, null, null, null);
        this.deadLetter = deadLetter;
        this.failStop = failStop;
    }

    @ApplicationScoped
    @Identifier(STRATEGY)
    public static class Factory implements KafkaFailureHandler.Factory {

        @Inject
        @Identifier(KafkaFailureHandler.Strategy.DEAD_LETTER_QUEUE)
        KafkaFailureHandler.Factory deadLetterFactory;

        @Inject
        @Identifier(KafkaFailureHandler.Strategy.FAIL)
        KafkaFailureHandler.Factory failStopFactory;

        @Override
        public KafkaFailureHandler create(KafkaConnectorIncomingConfiguration config, Vertx vertx,
                KafkaConsumer<?, ?> consumer, BiConsumer<Throwable, Boolean> reportFailure) {
            return new DeadLetterOrFailStop(config.getChannel(),
                deadLetterFactory.create(config, vertx, consumer, reportFailure),
                failStopFactory.create(config, vertx, consumer, reportFailure));
        }
    }

    @Override
    public <K, V> Uni<Void> handle(IncomingKafkaRecord<K, V> record, Throwable reason, Metadata metadata) {
        return isUnprocessable(reason)
            ? deadLetter.handle(record, reason, metadata)
            : failStop.handle(record, reason, metadata);
    }

    @Override
    public void terminate() {
        deadLetter.terminate();
        failStop.terminate();
    }

    private static boolean isUnprocessable(Throwable reason) {
        return reason instanceof RecordDeserializationException
            || reason instanceof UnprocessableMessageException;
    }
}
```

Why does it extend `KafkaDeadLetterQueue` instead of just implementing `KafkaFailureHandler`?
SmallRye hands an undeserializable record to the failure handler only if the Handler is an
`instanceof KafkaDeadLetterQueue`; otherwise the Receiver gets `null`. The class overrides
everything that uses the inherited state, so the `super(...)` arguments don't matter.

The channel configuration only changes its strategy name; the `dead-letter-queue.*` settings keep
working because the DLQ handler is SmallRye's own:

```properties
mp.messaging.incoming.fruit-deliveries.failure-strategy=dead-letter-or-fail-stop
```

When the channel stops, its offset stays uncommitted. After a restart (the stopped consumer makes
the application unhealthy, so the orchestrator restarts it) the consumer starts again at the record
that failed, and nothing needs replaying.

One more condition: fail-stop only protects the order of records if the Receiver processes them
one at a time. If the consumer method runs concurrently (for example, Receivers on virtual threads,
where SmallRye allows many messages in flight by default), limit it:

```properties
smallrye.messaging.worker.<virtual-thread>.max-concurrency=1
```

## What you gained

The Kafka side is complete. Every kind of bad message has its own reaction:

| What is wrong | Example | Where it is detected | Reaction |
|---|---|---|---|
| The values break a domain rule | quantity `-5`, blank name | `FruitDelivery.parse()` | Audit-log `INVALID`, skip, next message |
| The record can't be processed at all | invalid JSON, `"quantity": "abc"`, tombstone | deserializer / `rejectUnprocessable` | Dead-letter topic, next message |
| Something outside the record failed | database down | any other exception | `@Retry` 3×, then stop the channel without committing |

The reasoning behind the last two rows, and how to replay DLQ records, is in
[Kafka, "Unprocessable and invalid messages"](../../../technologies/kafka/README.md#unprocessable-and-invalid-messages).

## What is still wrong

Nothing on the Kafka side. Part 2 turns to the HTTP Receivers. Unlike a Kafka consumer, an HTTP
endpoint has someone waiting for the answer, and that changes what the `Invalid` branch should do.

---

← [Step 7](07-broken-messages.md) · [Overview](README.md) · [Step 9](09-http-declarative-valid.md) →
