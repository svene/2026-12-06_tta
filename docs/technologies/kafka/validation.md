# Kafka with validation

How the [validation Technique](../../techniques/validation/) applies at a [Kafka](README.md) consumer. The Technique is the same everywhere: untrusted input becomes a domain value only through `parse()`, and the caller switches over the sealed result. The only thing that differs at each boundary is what the invalid branch does.

## The invalid branch: log and skip

| Boundary | Synchronous caller? | The invalid branch |
|---|---|---|
| HTTP | yes, the client | answers `400` with the violations |
| Kafka | no, nobody to reject a message to | records the message with its violations, then skips it |

A Kafka consumer has no caller. Throwing is risky: depending on the failure strategy, it can stall the consumer or retry a poison message forever. "This message is invalid; log it and move on" is a normal business outcome, not an error, and that is exactly what the sealed result models. Never retry an invalid message, because a retry would not make it valid.

```java
public void receive(RawFruitDelivery message) {
    logReceived(message);                        // <OP>_RECEIVED, before any check
    rejectUnprocessable(message);                // null payload → UnprocessableMessageException → DLQ
    switch (FruitDelivery.parse(message.productName(), message.quantity())) {
        case ParsedFruitDelivery.Invalid invalid -> logInvalid(message, invalid);   // <OP>_INVALID, skip
        case FruitDelivery delivery -> inventoryHandler.updateFruitAmount(delivery);
    }
}
```

The record keeps the full content, so nothing is lost even without a dead-letter topic. Two realisations exist:

- **Scaffolder.** It logs `<OP>_INVALID` at WARN with the violations (`FieldViolation.of(invalid.violations())`, with the same field names as the HTTP boundaries) and, when the consumer has them, the topic, partition and offset.
- **Demo.** It writes an audit-log entry `"<Receiver>: INVALID"` whose details are `"<name>, <qty>: <violation messages>"`.

**Optional, per consumer:** an invalid message that must not be lost can go to the dead-letter topic as well. In its invalid branch, the Receiver throws `UnprocessableMessageException` with the violations as its message. Skipping stays the default. Decide for each consumer whose messages matter that much. The reasons for keeping business rejections out of the DLQ are in [Business rejections are not technical failures](unprocessable-messages.md#business-rejections-are-not-technical-failures).

## Unprocessable is not invalid

A message that fails *before* `parse()` is unprocessable, not invalid. Such a message:

- can't be deserialized (invalid JSON, `"quantity": "abc"`);
- is a tombstone;
- lacks the structure the Receiver reads (an unknown `type`, a missing id, a missing or `null`-holding list).

It goes to the dead-letter topic and is not written to the invalid log. The DLQ is its authoritative record, and it keeps the payload for replay. See [Unprocessable and invalid messages](README.md#unprocessable-and-invalid-messages).

## With a schema (Avro)

The demo has one channel that carries Avro instead of JSON. The schema sits in a schema registry (Apicurio), which Dev Services starts in dev and test, like Kafka. That channel shows what a schema changes at this boundary, and what it doesn't.

- **What stays the same: the Receiver.** It receives the class generated from the schema instead of a raw record, and it calls `parse()` exactly like the JSON Receivers. The domain type, its constraints, the tombstone check and the [parse ArchUnit rule](../../techniques/validation/) are unchanged.
- **What the schema takes over: structure.** A message that decodes against the schema has every field, with the right type, and has nothing `null` that the schema doesn't allow.
- **What the schema can't say: values.** Avro has no value constraints, so "at least 1" and "not blank" stay in the domain type. They are declared once, for every boundary, since the HTTP side has no schema at all. A schema-conforming message with `quantity = -5` is rejected by `parse()` as invalid.
- **What the schema does not guarantee: that the producer used it.** The broker accepts any bytes, and the deserializer trusts whatever schema id a message carries. Broker-side schema-id validation exists only in commercial brokers (Confluent Server, Redpanda), and even there it checks the id, not the payload. The guarantee comes from the consumer's own deserialization: it fetches the writer schema by the message's id and resolves it against its own reader schema.

So the consumer validates twice, and both checks are its own: deserializing checks the structure, and `parse()` checks the values. Avro moves structural errors to the producer's side, before the message is sent, for a producer who does use the schema. That, and controlled schema evolution, is what a schema adds.

| Message | Result |
|---|---|
| plain JSON (the producer ignored the schema: no magic byte, no schema id) | DLQ (`artifact reference cannot be null`) |
| unknown schema id | DLQ (the registry answers 404) |
| tombstone | DLQ through `UnprocessableMessageException`, as a real tombstone |
| schema-conforming, `quantity = -5` | `parse()` → invalid, logged, skipped |
| valid, but the registry is unavailable | **not** DLQ: retried, then the channel stops |

**The registry is a new transient failure.** On a JSON channel, a deserialization failure is always permanent. On an Avro channel, it can also mean that the registry is down, and dead-lettering those messages would dead-letter every valid message during the outage. A failure strategy only gets the exception's message, so the decision belongs in a SmallRye `DeserializationFailureHandler` (the demo's `SchemaRegistryFailureHandler` in `cross.kafka`), which sees the real exception:

- An `IOException` in the cause chain, or a registry answer ≥ 500, is retried (`schema-registry-failure-handler.retries` / `.backoff`, 3 times from 500 ms) and then thrown on. That stops the channel without committing.
- Anything else gets the default handling and goes to the DLQ.

Choices the demo made, and their alternatives:

- **A registry through Dev Services.** The alternatives were an in-memory `mock://` registry, which works within one JVM only and needs Confluent's serdes, and registry-less Avro single-object encoding, which uses a schema fingerprint instead of an id and keeps known schemas locally: no infrastructure, but no central contract and no compatibility check. The cost of the registry is one more container, about 1.7 s to start.
- **The schema stays with its owner, the producer, and the consumer copies it.** It is not put into a shared schema module. `inbound-kafka` copies the `.avsc` at build time (`maven-resources-plugin`, `generate-sources`) and generates its class from the copy (`avro-maven-plugin`). No Maven dependency joins the two modules. The External surrogate that produces the messages sends a `GenericRecord` and auto-registers the schema. The same generated class in two modules of one JVM would be a duplicate class (`banDuplicateClasses`), and a renamed copy would break Avro's lookup of the class by the writer schema's name.
- **The consumer has its own deserializer with a pinned reader schema**, instead of `apicurio.registry.use-specific-avro-reader`. That option finds the class through the thread's context class loader. On the Kafka consumer thread under `@QuarkusTest`, that loader is the JVM's `app` loader, not Quarkus's, so the record can't be cast to `SpecificRecord` and every message ended up in the DLQ.

## Testing

The consumer test plays the foreign producer ([Testing](README.md#testing)) and adds one case: an invalid message is skipped. It does not reach the Handler and is not on the DLQ, and the valid message sent after it is still processed. On an Avro channel, the test covers the table above. The registry outage gets a test of its own (the demo's `KafkaTransientFailureTest`).

## Sources

- the supermarket demo @07dadee, [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md):
  - "The decision: what the invalid branch does";
  - "Reference example: Kafka boundary";
  - "One channel with Avro";
  - "Why the invalid-branch decision hinges on 'synchronous caller?'";
  - "Why an Avro schema doesn't replace `parse()`".
- the kafka skill @544d9fe, [references/unprocessable-messages.md](https://github.com/svene/2026-11-17_ai-skills/blob/544d9fe/plugins/tta/skills/kafka/references/unprocessable-messages.md).
- [Quarkus: Using Apache Kafka with Schema Registry and Avro](https://quarkus.io/guides/kafka-schema-registry-avro); [Quarkus: Dev Services for Apicurio Registry](https://quarkus.io/guides/apicurio-registry-dev-services); [Apicurio Registry 3.1: Kafka client serializers/deserializers](https://www.apicur.io/registry/docs/apicurio-registry/3.1.x/getting-started/assembly-configuring-kafka-client-serdes.html).
