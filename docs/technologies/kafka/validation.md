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

A channel to an external system carries Avro, with its schema in a schema registry; a channel inside the system carries JSON ([Schemas](README.md#schemas)). The demo has one such Avro channel. Its registry is Apicurio, which Dev Services starts in dev and test, like Kafka. That channel shows what a schema changes at this boundary, and what it doesn't.

The class generated from the schema is the module's [Wire type](../../../GLOSSARY.md#validation), inbound and outbound, and nothing about the message shape is written by hand. It is a [Typed wire type](../../../GLOSSARY.md#validation): a [Text wire type](../../../GLOSSARY.md#validation) is not possible, so a field of the wrong type is a Structure error, and the message goes to the dead-letter topic ([architecture: Code generated from an API description](../../architecture/README.md#code-generated-from-an-api-description)).

- **What stays the same: the Receiver.** It receives the class generated from the schema instead of a raw record, and it calls `parse()` exactly like the JSON Receivers. The domain type, its constraints, the tombstone check and the [parse ArchUnit rule](../../techniques/validation/) are unchanged.
- **What the schema takes over: structure.** A message that decodes against the schema has every field, with the right type, and has nothing `null` that the schema doesn't allow.
- **What the schema can't say: values.** Avro has no value constraints, so "at least 1" and "not blank" stay in the domain type. They are declared once, for every boundary, since the HTTP side has no schema at all. A schema-conforming message with `quantity = -5` is rejected by `parse()` as invalid.
- **What the schema does not guarantee: that the producer used it.** The broker accepts any bytes, and the deserializer trusts whatever schema id a message carries. Broker-side schema-id validation exists only in commercial brokers (Confluent Server, Redpanda), and even there it checks the id, not the payload. The guarantee comes from the consumer's own deserialization: it fetches the writer schema by the message's id and resolves it against its own reader schema.

So the consumer validates twice, and both checks are its own: deserializing checks the structure, and `parse()` checks the values. Avro moves structural errors to the producer's side, before the message is sent, for a producer who does use the schema. That, and controlled schema evolution, is what a schema adds.

What the schema does not cover gets its own rules:

- **`parse()` on every channel**, with or without a schema.
- **Keys are strings.** A key with structure gets an Avro key schema of its own, under the registry subject `<topic>-key` (the value's subject is `<topic>-value`).
- **A header the code reads goes through `parse()`**, like any other untrusted input. A header nobody reads needs nothing.
- **The DLQ reason says what happened**, such as "no schema id" or "unknown schema id 42". Today the deserializer's own message ends up in `dead-letter-reason`, and it does not: plain JSON gives `artifact reference cannot be null`, an unknown schema id gives `ProblemDetails`. The failure handler that already tells a registry outage apart (below) is where the reason gets its text. The Scaffolder's `--avro` does this; the demo still gives the deserializer's message.
- **Our own outbound schema is registered on purpose.** The producer auto-registers it only in dev and test. Everywhere else the deployment registers it before the new version starts, under the subject `<topic>-value` with BACKWARD compatibility, and the build checks it offline against the last released schema, so an incompatible change fails before the registry refuses it.
- **What is registered is the schema the producer sends**, not the schema's source file. The producer's serializer finds its schema version by content, so each version of the application finds its own, and during a rolling deployment old and new instances send side by side. Code generation may change the schema text (Quarkus below), so the registered text comes from the generated class. Letting the producer use the subject's latest version instead breaks the rolling deployment: once the new version is registered, the old instances encode with a schema their class doesn't match and every send fails.

| Message | Result |
|---|---|
| plain JSON (the producer ignored the schema: no magic byte, no schema id) | DLQ (today's reason: `artifact reference cannot be null`; should be "no schema id") |
| unknown schema id | DLQ (the registry answers 404; today's reason: `ProblemDetails`; should be "unknown schema id N") |
| tombstone | DLQ through `UnprocessableMessageException`, as a real tombstone (the Scaffolder: skipped without `--validation`, DLQ with it) |
| schema-conforming, `quantity = -5` | `parse()` → invalid, logged, skipped |
| valid, but the registry is unavailable | **not** DLQ: retried, then the channel stops |

**The registry is a new transient failure.** On a JSON channel, a deserialization failure is always permanent. On an Avro channel, it can also mean that the registry is down, and dead-lettering those messages would dead-letter every valid message during the outage. A failure strategy only gets the exception's message, so the decision belongs in a SmallRye `DeserializationFailureHandler` (`SchemaRegistryFailureHandler`, in `cross.kafka` in the demo and in `cross.messaging` in the Scaffolder), which sees the real exception:

- An `IOException` in the cause chain, or a registry answer ≥ 500, is retried (`schema-registry-failure-handler.retries` / `.backoff`, 3 times from 500 ms) and then thrown on. That stops the channel without committing.
- Anything else gets the default handling and goes to the DLQ.

Choices the demo made, and their alternatives:

- **A registry through Dev Services.** The alternatives were an in-memory `mock://` registry, which works within one JVM only and needs Confluent's serdes, and registry-less Avro single-object encoding, which uses a schema fingerprint instead of an id and keeps known schemas locally: no infrastructure, but no central contract and no compatibility check. The cost of the registry is one more container, about 1.7 s to start.
- **The schema stays with its owner, the producer, and the consumer copies it.** It is not put into a shared schema module. `inbound-kafka` copies the `.avsc` at build time (`maven-resources-plugin`, `generate-sources`) and generates its class from the copy (`avro-maven-plugin`). No Maven dependency joins the two modules. The External surrogate that produces the messages sends a `GenericRecord` and auto-registers the schema. The same generated class in two modules of one JVM would be a duplicate class (`banDuplicateClasses`), and a renamed copy would break Avro's lookup of the class by the writer schema's name.

  A prototype on a Scaffolder project ([An Avro channel in a Scaffolder project](https://github.com/svene/2026-12-06_tta/issues/34), branch `prototype/avro-channel`) simplifies this. The schema copy sits in the consuming module's `src/main/avro`, and Quarkus's own code generation (`quarkus-maven-plugin:generate-code` with `quarkus-avro`) replaces the `avro-maven-plugin`; `quarkus-avro` also adds `avro.java.string`, so strings arrive as `String`. The surrogate has to use the consumer's namespace; a real producer with another namespace would need an alias in the consumer's copy, which was not tried. `mvn verify` grew from 21–25 s to 42–43 s, about 11 s of it the registry outage test.

  The Scaffolder's `--avro` follows the prototype (quarkus-avro, the copy in `src/main/avro`). Its External surrogate is inert outside dev and test, and in dev `POST /dev/send-deliveries` (`?broken=true` for a message without schema id) plays the producer by hand. `verify` of a generated project: 17 s with Kafka alone, 43 s with `--avro`.
- **Registration at deployment, in Quarkus.** `apicurio.registry.auto-register=true` is set only in `%dev` and `%test`. The deployment registers the file the build writes, `target/registry/<topic>-value.avsc`, with the `register` goal of the `apicurio-registry-maven-plugin` or the registry's REST API. That file is the generated class's schema exactly as the serializer sends it (`getClassSchema().toString()`), not the `.avsc` source: `quarkus-avro` adds `"avro.java.string":"String"` to the generated schema, so the source text never matches by content. `apicurio.registry.find-latest` is not used, for the rolling-deployment reason above. A test with auto-register off registers that file and then a newer version, and shows that the old class still sends.
- **The consumer has its own deserializer with a pinned reader schema**, instead of `apicurio.registry.use-specific-avro-reader`. That option finds the class through the thread's context class loader. On the Kafka consumer thread under `@QuarkusTest`, that loader is the JVM's `app` loader, not Quarkus's, so the record can't be cast to `SpecificRecord` and every message ended up in the DLQ.

## Testing

The consumer test plays the foreign producer ([Testing](README.md#testing)) and adds one case: an invalid message is skipped. It does not reach the Handler and is not on the DLQ, and the valid message sent after it is still processed. On an Avro channel, the test covers the table above. The registry outage gets a test of its own (the demo's `KafkaTransientFailureTest`).

An Avro channel adds two tests without a broker:

- **`AvroArchitectureTest`** keeps the generated classes in place. A generated class is recognised by `@org.apache.avro.specific.AvroGenerated`; it lives in a Technology module, only Technology modules use Avro, and no Handler or SPI sees a generated class ([Quarkus + Maven: architecture tests](../../architecture/quarkus-maven.md#architecture-tests)).
- **The offline compatibility test** checks with Avro's `SchemaCompatibility` that the consumer's copy can read every schema the producer has published, kept in `src/test/resources/avro-history/*.avsc`. For our own outbound schema it checks the new schema against the last released one.

## Sources

- the supermarket demo @07dadee, [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md):
  - "The decision: what the invalid branch does";
  - "Reference example: Kafka boundary";
  - "One channel with Avro";
  - "Why the invalid-branch decision hinges on 'synchronous caller?'";
  - "Why an Avro schema doesn't replace `parse()`".
- the kafka skill @544d9fe, [references/unprocessable-messages.md](https://github.com/svene/2026-11-17_ai-skills/blob/544d9fe/plugins/tta/skills/kafka/references/unprocessable-messages.md).
- [Quarkus: Using Apache Kafka with Schema Registry and Avro](https://quarkus.io/guides/kafka-schema-registry-avro); [Quarkus: Dev Services for Apicurio Registry](https://quarkus.io/guides/apicurio-registry-dev-services); [Apicurio Registry 3.1: Kafka client serializers/deserializers](https://www.apicur.io/registry/docs/apicurio-registry/3.1.x/getting-started/assembly-configuring-kafka-client-serdes.html).
