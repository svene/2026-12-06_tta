# Kafka with Quarkus

How the [Kafka Technology](README.md) is realised with Quarkus and SmallRye Reactive Messaging. A project the tta Scaffolder made with `kafka=true` has all of this. Its `feature.order` slice is the reference: an order is published to topic `orders`, then consumed and stored again. Delete the slice once a real message exists, but keep the project's `docs/kafka-messaging.md`.

## What a slice consists of

| Where | What | In the order slice |
|---|---|---|
| `core` | the Handler, the domain type and the SPI | `OrderHandler.submit(Order)` publishes through `OrderSPI`. `OrderHandler.receive(Order)` stores the order and fires the CDI event `OrderReceived`. |
| `outbound-kafka` | a `*Service` implementing the SPI with an `Emitter`, and the module's own message record | `OrderPublishService` sends on channel `orders-out` to topic `orders`, as JSON (`ObjectMapperSerializer`). Its message record is nested in the service. |
| `inbound-kafka` | a `*Receiver` with `@Incoming`, its message type and its deserializer | `OrderMessageReceiver` consumes channel `orders-in` with `OrderMessageDeserializer`, then maps the `OrderMessage` to an `Order`. |
| `app-server` | the channel config and the tests | `mp.messaging.outgoing.orders-out.*`, `mp.messaging.incoming.orders-in.*`, `OrderRoundTripTest`, `OrderMessageReceiverTest` |

## Configuration

- **Broker.** Leave `kafka.bootstrap.servers` unset for dev and test, and say so in a comment. Quarkus Dev Services then starts one broker in dev mode and in tests, which needs Docker. External surrogates in the same process share it. In production, set it to the cluster.
- **Topics.** Dev Services creates a topic up front when it is listed, e.g. `quarkus.kafka.devservices.topic-partitions.orders=1`.
- **Offsets.** Set `auto.offset.reset=earliest` for `%dev` and `%test`, so a message sent before the consumer joined is not lost.
- **Outgoing channel:**

  ```properties
  mp.messaging.outgoing.orders-out.connector=smallrye-kafka
  mp.messaging.outgoing.orders-out.topic=orders
  mp.messaging.outgoing.orders-out.value.serializer=io.quarkus.kafka.client.serialization.ObjectMapperSerializer
  ```

- **Incoming channel with a dead-letter topic:**

  ```properties
  mp.messaging.incoming.orders-in.connector=smallrye-kafka
  mp.messaging.incoming.orders-in.topic=orders
  mp.messaging.incoming.orders-in.value.deserializer=<root>.feature.order.OrderMessageDeserializer
  mp.messaging.incoming.orders-in.fail-on-deserialization-failure=false
  mp.messaging.incoming.orders-in.failure-strategy=dead-letter-queue
  mp.messaging.incoming.orders-in.dead-letter-queue.topic=orders-dlq
  mp.messaging.incoming.orders-in.dead-letter-queue.value.serializer=io.quarkus.kafka.client.serialization.ObjectMapperSerializer
  ```

  The DLQ's value serializer must be set. SmallRye cannot derive it from a custom deserializer.

## The DLQ mechanics

- **Deserialization failures never reach the Receiver.** With `fail-on-deserialization-failure=false` and a dead-letter strategy, SmallRye itself writes the original bytes to the DLQ. It adds the headers `dead-letter-reason`, `dead-letter-topic` and the others.
- **Structural problems the Receiver detects** make it throw `UnprocessableMessageException`. The scaffolder puts it in `cross.messaging`; the demo has it in `cross.kafka`. The message is nacked, and the exception message becomes the `dead-letter-reason` header. A tombstone is written to the DLQ as JSON `null`, not as a tombstone. On the demo's Avro channel it stays a real tombstone.
- **Retries.** The Receiver method carries MicroProfile Fault Tolerance's `@Retry(maxRetries = 3, delay = 1, delayUnit = ChronoUnit.SECONDS)`, 3 retries 1 s apart in both the scaffolder and the demo. Where the Receiver throws `UnprocessableMessageException`, the `@Retry` must name it in `abortOn`. Every other exception counts as transient.
- **Thread.** A retrying Receiver must not block the event loop. The scaffolder (since 1.1.0) and the demo use `@RunOnVirtualThread` on the method, as the [virtual threads](../../techniques/virtual-threads/README.md) Technique requires, with the [concurrency cap](../../techniques/virtual-threads/quarkus.md#kafka) that keeps messages one at a time and in order. Up to 1.0.0 the scaffolder used `@Blocking`.
- **Failure strategy after the retries.**
  - `failure-strategy=dead-letter-queue`, the standard one used by the scaffolder, sends the message to the DLQ.
  - The demo registers a custom strategy, `failure-strategy=dead-letter-or-fail-stop` (`DeadLetterOrFailStop` in `inbound-kafka`). It dead-letters only an `UnprocessableMessageException`, and for anything else it stops the channel without committing.
  - See [Trade-offs](README.md#trade-offs).

## Emitter or KafkaProducer?

In production code, send with a SmallRye `Emitter`. In tests that play a foreign system, especially with messages that are bad on purpose, send with a plain `KafkaProducer`.

**Emitter: the application sends as part of what it does.**

- It uses the same model as `@Incoming`: code calls `emitter.send(...)` on a channel and does not know about Kafka.
- Topic, serializer, acks and retries live in `application.properties` (`mp.messaging.outgoing.<channel>.*`), so they change without code changes.
- Quarkus manages the lifecycle, health checks, metrics, tracing and Dev Services.
- It supports message metadata, acknowledgement (`send` returns a `CompletionStage`) and backpressure.
- It belongs in an `outbound-kafka` `*Service` that implements an SPI.

**KafkaProducer: you need Kafka itself, not the messaging abstraction.**

- **Tests that play an outside system.** They send raw bytes the way a foreign producer would, with no channel config and none of the application's serializers.
- **Sending what the abstraction will not:** tombstones, malformed payloads, specific keys, partitions, headers or timestamps.
- **Kafka features the connector does not cover well,** such as transactions across several sends with fine control.
- **Code outside Quarkus messaging:** tools, migration scripts, admin utilities.
- **The cost:** you configure it, close it and handle its errors yourself. You get no config-driven channels, no health checks and no tracing.

**In tests:**

- **The application's own Emitter** (through the Handler, as in `OrderRoundTripTest`) or SmallRye's `InMemoryConnector` is fine for the happy path with well-formed messages.
- **A plain `KafkaProducer`** is better when the test plays the outside world. `OrderMessageReceiverTest` builds one from `kafka.bootstrap.servers`, which Dev Services sets, with `StringSerializer`s, so it needs no extra config. It can send `{not json` and tombstones, and it reads `orders-dlq` with a plain `KafkaConsumer`.
- **`KafkaCompanion`** (`quarkus-test-kafka-companion`) wraps a plain producer and consumer for tests and would shorten topic-reading helpers. The scaffolder leaves it out to avoid the extra dependency.

## Conventions test

From tta 0.7, `KafkaConventionsTest` in `app-server` fails the build when:

- a consumer lacks the dead-letter config, or lacks `earliest` in dev and test;
- with validation, a `@Retry` consumer retries unprocessable messages (up to 1.0.0 also: a `@Retry` consumer is not `@Blocking`; since 1.1.0 [`ArchitectureTest`](../../techniques/virtual-threads/quarkus.md#enforcement) checks the thread);
- a broker address hides Dev Services;
- a class other than an outbound `*Service` sends;
- `core` uses a Kafka type;
- a message type comes from another module;
- a message record is not registered for reflection (since 2.5.0, [Native image](#native-image));
- `docs/kafka-messaging.md` loses its README link.

Each failure message says what to change. The other rows of the [rules table](README.md#what-enforces-them) need review.

## Native image

**Every message record carries `@RegisterForReflection`, nested ones included.** A native image keeps only the reflection data the build registers. Quarkus registers the type a channel sends or receives as JSON, but not a record nested in it. Without the annotation, Jackson fails on such a message ("No serializer found for class …"), in the native image only:

```java
@RegisterForReflection
record OrderMessage(long id, Note note) {
    @RegisterForReflection
    record Note(String text) {}
}
```

A class generated from an Avro schema needs nothing: Quarkus registers it.

The Scaffolder does this since 2.5.0, and `KafkaConventionsTest` checks every record in `inbound-kafka` and `outbound-kafka`. A project that takes over the new test annotates its own message records, or its build fails.

A generated project with Kafka, Avro and Validation was compared with its JVM build, by hand and once. The topics are identical: orders, deliveries in three schema versions, invalid and unreadable messages, the dead-letter topics and an outage of the registry. Not tried: Kafka with an HTML UI, and a well-formed message dead-lettered after its retries.

## With htmx-hono

When a message is processed asynchronously, the result does not exist yet when the Action answers. The page shows the order as pending and learns of the result over the [Push channel](../../../GLOSSARY.md#ui) ([Server push](../../techniques/server-push/README.md)). In the Scaffolder's orders, with htmx + Hono and with Hono in front alike:

1. `OrderActionReceiver` (POST `/orders`) calls `submit`, broadcasts `OrderPlaced` with the order's id, and answers `204` with `HX-Trigger: OrderPlaced`. The form comes back empty, and the order lists fetch again and show the order as "sent".
2. Once the order has come back from Kafka and its status is stored, `OrderEventReceiver` observes `OrderReceived` and broadcasts it with the order's id on `GET /ui-events` (`UiEventsSSE`).
3. The `hx-ui-events` extension fires each message as an event on `document.body`.
4. The order lists fetch again, and the order is no longer "sent". They list `OrderPlaced`, `OrderReceived` and `ChannelOpened`, with `hx-sync="this:queue last"` and `hx-swap="outerMorph"` ([A component that listens](../../techniques/server-push/htmx.md#a-component-that-listens)).

A list fetches again on every `OrderReceived`, whatever its id. A fetch per row would need a Component route and a View model for one order, for no visible gain.

**Several replicas.** `orders-in` is on one shared consumer group, so one replica processes each order and only that replica's pages get `OrderReceived`. The other pages catch up at their next fetch or on `ChannelOpened`. A shared store for the orders and a topic of its own for the UI events, `ui-events` with a consumer group per replica, close this: the replica that processed the order stores the status and then sends the UI event to all. The Scaffolder keeps orders in memory and documents the limit ([Fan-out across replicas](../../techniques/server-push/quarkus.md#fan-out-across-replicas)).

## Sources

See the [Kafka Technology](README.md#sources).
