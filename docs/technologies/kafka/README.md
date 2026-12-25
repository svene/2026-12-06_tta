# Kafka

A [Technology](../../../GLOSSARY.md#the-architecture): messages on Kafka topics: JSON on a channel inside the system, Avro with a schema registry on a channel to an external system ([Schemas](#schemas)). It brings two [Technology modules](../../../GLOSSARY.md#structure): `inbound-kafka` consumes and `outbound-kafka` publishes.

## What it is

An application uses Kafka in two directions:

- **Inbound.** An outside system publishes events ("goods arrived", "item picked", "store occupancy"), and the application consumes them. Nobody waits for the application's answer.
- **Outbound.** The application publishes a message for someone else, such as an order to a supplier whose answer comes back later on another topic.

The two directions are independent modules, even when one application both publishes and consumes the same topic.

## Where it sits in TTA

```mermaid
flowchart LR
    T1[(topic)] --> R["*Receiver<br/>inbound-kafka"]
    R --> H["*Handler<br/>core"]
    H --> S["*SPI<br/>core"]
    S -. implemented by .-> P["*Service<br/>outbound-kafka"]
    P --> T2[(topic)]
```

- **Receiver** (`inbound-kafka`): it consumes one channel, maps the message to domain values and calls a Handler. Like every Receiver, it never calls an SPI, and it never writes the audit log itself. The Handler does that, so that the audit trail records what the application decided, not the raw message ([architecture: Who may call whom](../../architecture/README.md#who-may-call-whom)).
- **Service** (`outbound-kafka`): it implements an SPI from `core` by publishing. An SPI that publishes to Kafka looks exactly like one that calls REST synchronously. The asynchrony stays inside the Service ([architecture: Synchronous and asynchronous SPIs look the same](../../architecture/README.md#synchronous-and-asynchronous-spis-look-the-same)).
- **Message types belong to their module.** `inbound-kafka` and `outbound-kafka` never share a message type, even for the same topic: modules do not depend on each other. Each one declares its own type with the same wire shape. No Kafka type appears in `core`.
- **One Handler, many Receivers.** A Kafka Receiver often drives a Handler that HTTP Receivers drive as well ([architecture: One Handler, many Receivers](../../architecture/README.md#one-handler-many-receivers)).

## Rules

### Channels and topics

- **One channel per direction.** A channel is the application's name for one direction on one topic. When the application both consumes and publishes a topic, the two channels need different names, because a messaging framework such as SmallRye Reactive Messaging does not allow one name for both. Name the outgoing channel `<topic>-out`. The tta Scaffolder also names the incoming channel `<topic>-in` (the demo uses the bare topic name instead). Keep one convention per project. `-in`/`-out` is the clearer one.
- **Key by the entity whose messages must stay in order.** Kafka keeps order only within a partition, and a key always lands on the same partition. For example, keying cart events by cart id makes a cart's picks arrive before its checkout.
- **Snapshot topics.** Some topics carry state, not events: each message is the latest state of one entity ("store 7: 40 customers inside, 3 tills open"), keyed by the entity's id, and only the newest per key counts.
  - The consumer stores a snapshot only if it is newer than the stored one, in one conditional upsert. A redelivered or overtaken message then changes nothing, with no inbox table, even when several instances consume.
  - A history of snapshots stays idempotent if its key is (entity, measured at).
  - Kafka's log compaction (`cleanup.policy=compact`) is made for a keyed snapshot topic: it keeps the latest record per key.
  - A rate (throughput, say) is better taken from a snapshot the source reports than counted from events in the application. A current value can be repeated or lost without harm, and with several instances each one sees only its own partitions.
- **Consumers are idempotent.** Kafka delivers at least once, so every Receiver must tolerate a redelivery. Snapshots get this from the newer-than check. Events need a business key that makes the second delivery a no-op. For example, a pick *sets* the cart's quantity instead of adding to it, and a cart is checked out only once, so a redelivered checkout sells nothing twice.

### Schemas

Whether a channel has a schema depends on the other end, not on the Technology:

- **A channel to an external system has an Avro schema in a schema registry** (Apicurio with Quarkus). The schema is the channel's [API description](../../../GLOSSARY.md#boundary): the class generated from it is the module's [Wire type](../../../GLOSSARY.md#validation), in and out, and nothing about the message shape is written by hand ([architecture: Code generated from an API description](../../architecture/README.md#code-generated-from-an-api-description)).
- **A channel inside the system has no schema.** Both ends are ours and are released together, so the messages are JSON, the message types are hand-written records, and a round-trip test catches a drift.
- **The producer owns the schema.**
  - Inbound: the external system owns it. The consumer keeps a copy in its own module and runs an offline compatibility test (Avro's `SchemaCompatibility`) of that copy against the schemas the producer has published, so a change that would break reading fails the build, not production.
  - Outbound: we own it. It lives in our repo, in `outbound-kafka`, and we register it ([Kafka with validation: With a schema](validation.md#with-a-schema-avro) has the registration rules).
  - When the application both publishes and consumes one topic, `outbound-kafka` holds the `.avsc` and `inbound-kafka` copies it at build time. No Maven dependency joins the two modules.
- **Other registry formats** (Protobuf, JSON Schema) are allowed under the same rule. Only Avro is documented here.
- **No AsyncAPI document and no channel list.** An AsyncAPI document carries neither the message shape (the Avro schema does) nor anything the build checks about the channels. The channels are described by the configuration, the registry subject `<topic>-value` and the code. Should an external party require an AsyncAPI document, writing it is a new effort.
- **`parse()` on every channel**, with or without a schema: a schema checks the structure, never the values.

### Unprocessable and invalid messages

A consumer has no caller to reject a message to. What it does with a message it cannot use is a rule for every consumer. The background (poison pills, DLQ versus stop versus skip, transient failures, replay, business rejections) is in [Handling unprocessable Kafka messages](unprocessable-messages.md).

```mermaid
flowchart TD
    M[message] --> D{deserializes?}
    D -- no --> DLQ[(dead-letter topic<br/>&lt;topic&gt;-dlq)]
    D -- yes --> RCV["Receiver logs &lt;OP&gt;_RECEIVED"]
    RCV --> U{structure readable?<br/>not a tombstone}
    U -- no: UnprocessableMessageException --> DLQ
    U -- yes --> P{"parse()"}
    P -- Invalid --> LOG["log &lt;OP&gt;_INVALID, skip"]
    P -- valid --> H[Handler]
    H -- other exception --> RT[retry in place]
    RT -- still failing --> X{failure strategy}
    X -- standard --> DLQ
    X -- fail-stop --> STOP[stop the channel<br/>without committing]
```

- **Unprocessable**: a message that can't be deserialized, a tombstone (null value), or a structure the Receiver can't read (an unknown `type`, a missing required field or list, `null` entries in it). It goes to the **dead-letter topic** `<topic>-dlq` with its original bytes, so it can be replayed. It never stops the channel. Do not retry it, because it will fail the same way every time.
- **Invalid**: well-formed, but it breaks a domain constraint. This applies only with the [validation Technique](../../techniques/validation/). Log it with its full content and skip it. See [Kafka with validation](validation.md).
- **Transient**: any other exception, such as the database being down. Retry it in place, a few times, with a delay. What happens after the last retry depends on the failure strategy. This is a trade-off; see [Trade-offs](#trade-offs).
- **Log first.** The Receiver logs `<OP>_RECEIVED` before any check, and records a null payload as `null payload (tombstone)`. Handlers log `<OP>_PROCESSING`, so a `…_RECEIVED` entry always comes from the inbound adapter. A retry runs the Receiver again, so `…_RECEIVED` can appear more than once.

### Sending

- **Production code sends through the framework's messaging abstraction**, and only inside an `outbound-kafka` Service. With Quarkus, that abstraction is a SmallRye `Emitter`.
- **A test that plays a foreign system uses the plain Kafka client.** Such a test can send what the application's own serializers never would: tombstones, malformed payloads, specific keys, partitions and headers. It also avoids testing the application with the application's own help. See [Emitter or KafkaProducer](quarkus.md#emitter-or-kafkaproducer).

### What enforces them

| Rule | Severity | Enforced by |
|---|---|---|
| every consumer has a dead-letter topic and does not fail on a deserialization failure | major | `KafkaConventionsTest` (tta ≥ 0.7) |
| a dead-letter topic has its value serializer | major | `KafkaConventionsTest` |
| an invalid or unprocessable message is never retried; a `@Retry` aborts on `UnprocessableMessageException` | major | `KafkaConventionsTest` (the abort, with validation); review |
| a retrying consumer runs off the event loop | minor | `KafkaConventionsTest` |
| a null payload is logged and dead-lettered, never dropped silently | minor | review |
| no broker address for dev or test (it hides Dev Services) | minor | `KafkaConventionsTest` |
| consumers read from `earliest` in dev and test | minor | `KafkaConventionsTest` |
| only an `outbound-kafka` `*Service` sends; no plain producer in production code | minor | `KafkaConventionsTest` |
| every Receiver and Service has a `@QuarkusTest` in `app-server`; a consumer test plays a foreign producer | minor | review |
| no message type shared between `inbound-kafka` and `outbound-kafka`; no Kafka type in `core` | major | `KafkaConventionsTest` |
| with Quarkus: every message record is registered for reflection, nested ones included ([Native image](quarkus.md#native-image)) | minor | `KafkaConventionsTest` (tta ≥ 2.5) |
| with validation: invalid → `<OP>_INVALID` and skip, unprocessable → dead-letter topic | major | review |
| a class generated from an Avro schema lives in a Technology module and is used only there; no Handler or SPI sees it | major | `AvroArchitectureTest` |
| the consumer's copy of an external schema can read what the producer has published | major | the offline compatibility test |
| a channel inside the system has no schema; a channel to an external system has one | minor | review |

## Applying it to a new feature

To consume a new topic:

1. In `core`, add the domain type, which has a `parse()` when validation is used, and the Handler method.
2. In `inbound-kafka`, under the feature's package, add:
   - the module's own message type;
   - a `*Receiver` that logs `<OP>_RECEIVED`, throws `UnprocessableMessageException` for what it can't read, parses, and calls the Handler.
3. Configure the incoming channel: the topic, the deserializer, the dead-letter topic and its value serializer, `earliest` in dev and test, and the retry.
4. Add a `@QuarkusTest` in `app-server` that plays the foreign producer. It covers:
   - a valid message;
   - an invalid message;
   - `{not json`;
   - a tombstone.

   After each bad message it sends a valid one, which must still be processed.

To publish a new message:

1. In `core`, add a `*SPI` (or reuse one), and the Handler method that calls it.
2. In `outbound-kafka`, add a `*Service` that implements the SPI with an `Emitter` on channel `<topic>-out`, and the module's own message type.
3. Configure the outgoing channel: the topic and the serializer.
4. Add a `@QuarkusTest` that goes through the Handler and reads the topic with a plain consumer.

For a channel to an external system, the message type is not written but generated: put the schema (the producer's copy for a consumer, our own for a publisher) into the module, generate the class from it, add the schema history for the offline compatibility test, and configure the registry serde instead of JSON ([Kafka with validation: With a schema](validation.md#with-a-schema-avro)).

The concrete code and keys are in [Quarkus](quarkus.md).

## Testing

- Test Receivers and Services as `@QuarkusTest`s in `app-server` against a real broker. Dev Services starts it, so the tests need Docker.
- **A round-trip test** (`OrderRoundTripTest` in a scaffolded project) goes through the application: the Handler publishes, the consumer receives, and the test waits with Awaitility until the result is stored. It reads the topic with a plain consumer to check the JSON.
- **A consumer test** (`OrderMessageReceiverTest`, or the demo's `KafkaMalformedMessageTest`) plays the foreign producer with `String` serializers. It checks:
  - the invalid message is skipped: it does not reach the Handler and is not on the DLQ;
  - `{not json` lands on the DLQ unchanged, with `dead-letter-topic` set to the source topic;
  - a tombstone lands on the DLQ with its `dead-letter-reason`;
  - the next valid message is still processed.
- **A transient-failure test** (the demo's `KafkaTransientFailureTest`) makes the Handler fail and checks the retries and their outcome. In the demo, that outcome is that the channel stops, and also that the schema registry's outage is handled.

## Trade-offs

- **The failure strategy after the retries.** Two realisations exist:
  - **Standard dead-letter queue** (the tta Scaffolder and the kafka skill). After its retries, a transient failure also goes to the DLQ. It is simple and uses the framework's own strategy. The cost is that a long outage of a dependency dead-letters every valid message that arrives during it, and each one needs a replay.
  - **Dead-letter or fail-stop** (the demo's custom `DeadLetterOrFailStop`). Only unprocessable messages go to the DLQ. A transient failure stops the channel without committing, so the message is processed again after a restart and nothing needs replaying. This is the common-practice answer ([Transient failures: retry, then stop](unprocessable-messages.md#transient-failures-retry-then-stop)), and the right one for ordered streams. Its cost is custom code, and the stopped channel must make the service unhealthy, or nobody notices.

  Choose fail-stop where a message must not be delayed silently or the order matters.
- **Invalid messages are skipped, not dead-lettered, by default.** The dead-letter topic then keeps its meaning ("something is broken"), and the log keeps the content. A consumer whose invalid messages must not be lost can send them to the dead-letter topic too. Decide this per consumer ([Kafka with validation](validation.md)).
- **A schema only on channels to an external system.** Inside the system, a schema would cost a registry, a generated class and a compatibility check, to guard an end that is released with ours anyway. The other end of an external channel is released on its own schedule, which is what a schema and its compatibility check protect against. The cost of the rule: a channel that becomes external later gets its schema then, and its message type changes from a hand-written record to a generated class.
- **No message type is shared between modules.** The two copies of a message type must keep the same wire shape by hand. A round-trip test catches a drift.

## Sources

- the supermarket demo @07dadee:
  - [kafka-unprocessable-messages.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/kafka-unprocessable-messages.md);
  - [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md), "Reference example: Kafka boundary" and "One channel with Avro";
  - [concepts.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/concepts.md), "Kafka channel naming", "Customer checkout" and "Store occupancy".
- the [kafka skill](https://github.com/svene/2026-11-17_ai-skills/tree/544d9fe/plugins/tta/skills/kafka) @544d9fe, with `references/unprocessable-messages.md` and its conformance checklist.
- the wayfinder map [Contracts beyond HTTP](https://github.com/svene/2026-12-06_tta/issues/13) (2026-12-12), its tickets [How messages get a schema](https://github.com/svene/2026-12-06_tta/issues/15), [An Avro channel in a Scaffolder project](https://github.com/svene/2026-12-06_tta/issues/34) and [What covers what the message schema doesn't](https://github.com/svene/2026-12-06_tta/issues/35).
- the tta Scaffolder's [kafka templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/kafka) @60e0702, with `docs/kafka-messaging.md`.
- the Scaffolder's [PR 145](https://github.com/svene/2026-11-29_tta-scaffolder/pull/145), released in 2.5.0, for the native image.
