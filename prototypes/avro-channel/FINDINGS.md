# THROWAWAY PROTOTYPE: one Avro channel in a Scaffolder project

> This directory is a throwaway prototype on the branch `prototype/avro-channel`. It is never merged. It answers the
> wayfinder ticket "An Avro channel in a Scaffolder project" (#34, map #13 "Contracts beyond HTTP"). Nothing here is
> a rule of TTA.

`shop/` is a project made by the tta Scaffolder 0.16.0 (Quarkus 3.40.1.2, Java 25), with one Avro channel added by
hand. The Scaffolder command:

```
tta shop --group-id org.acme --artifact-id shop --package org.acme.shop --java 25 --kafka --no-htmx-hono \
  --no-hono-in-front --validation --no-openapi --no-playwright --yes --non-interactive
```

The Avro channel is `deliveries`: a supplier (External surrogate) sends `DeliveryNotification` in Avro, with the schema
in Apicurio Registry; `inbound-kafka` reads it and turns it into the domain value `Delivery` with `parse()`. Modelled on
the order slice and on the demo's bakery-deliveries (tutorial steps 15 and 16). `./mvnw verify` is green on Quarkus
3.40.1.2.

## What the channel looks like

```mermaid
flowchart LR
  S["external-inbound-kafka<br/>SupplierDeliveries<br/>GenericRecord, schema v1"] -- "Avro + schema id" --> T[(deliveries)]
  S -. "registers v1" .-> R[(Apicurio Registry<br/>Dev Services)]
  T --> D["inbound-kafka<br/>DeliveryNotificationDeserializer<br/>reader schema pinned (v2)"]
  D -. "writer schema by id" .-> R
  D --> RC["DeliveryNotificationReceiver<br/>Delivery.parse()"]
  RC --> H["core<br/>DeliveryHandler"]
  D -- "undecodable" --> DLQ[(deliveries-dlq)]
  RC -- "tombstone" --> DLQ
```

- **Schema**: `inbound-kafka/src/main/avro/DeliveryNotification.avsc`, in the Technology module that reads it. The
  consumer's copy is v2 (adds `deliveryNote`, optional, default null); the surrogate writes v1.
- **Code generation**: quarkus-avro, run by `quarkus-maven-plugin:generate-code` in `inbound-kafka` itself (a library
  module without `quarkus:build`). Output `target/generated-sources/avsc/.../DeliveryNotification.java`,
  `@AvroGenerated`, extends `SpecificRecordBase`, `String` fields are `java.lang.String` by default. No
  avro-maven-plugin.
- **Wire type**: the generated `DeliveryNotification`, a Typed wire type. No hand-written record.
- **Receiver**: reads the generated class, rejects a tombstone (`UnprocessableMessageException` -> DLQ), calls
  `Delivery.parse(...)`; an invalid value is logged (`DELIVERY_INVALID`) and skipped, same as the JSON order slice.
- **Deserializer**: own subclass of Apicurio's `AvroKafkaDeserializer`, reader schema pinned to the generated class
  (the demo's workaround, still needed, see below).
- **Registry outage**: `SchemaRegistryFailureHandler` (`cross.messaging`, inbound-kafka), the demo's handler unchanged.
- **Registry**: Apicurio through Dev Services; `apicurio.registry.url` is not set anywhere.

## Result table, as the tests show it

| Message | Result | Test |
|---|---|---|
| Valid Avro (writer v1, reader v2) | reaches `DeliveryHandler` | `valid_delivery_reaches_the_handler` |
| Schema-conforming, quantity -5 | `parse()` -> Invalid, logged, skipped; not in DLQ | `invalid_value_is_rejected_by_parse_and_skipped_not_dead_lettered` |
| Plain JSON (no magic byte) | DLQ, reason `artifact reference cannot be null`; channel keeps consuming | `plain_json_goes_to_dlq_and_channel_keeps_consuming` |
| Magic byte + unknown schema id | DLQ, reason `io.apicurio.registry.rest.client.models.ProblemDetails` (the 404); channel keeps consuming | `unknown_schema_id_goes_to_dlq_and_channel_keeps_consuming` |
| Tombstone | DLQ via `UnprocessableMessageException`, value null | `tombstone_goes_to_dlq_and_channel_keeps_consuming` |
| Registry unreachable (consumer's URL points to port 1) | retried (2 x 50 ms in the test), then the handler throws: not in DLQ, no offset committed, channel stops (SRMSG18241, SRMSG18217) | `DeliveryRegistryOutageTest` |

All in `app-server/src/test/java/org/acme/shop/feature/delivery/`. The DLQ keeps the original bytes even though
`dead-letter-queue.value.serializer` is `AvroKafkaSerializer`. The unknown-id reason is only the class name of the
404 body: unhelpful in the DLQ header.

Works with `failure-strategy=dead-letter-queue` (which `KafkaConventionsTest` requires); the demo used
`dead-letter-or-fail-stop`. A throwing failure handler still stops the channel.

## Avro-specific changes (file list)

Commits on top of the Scaffolder output (the generated project's own git history, kept outside this repo at
`/home/se/.claude/jobs/2471a2d4/tmp/proto-avro/shop`):

| File | What |
|---|---|
| `pom.xml` | module `external-inbound-kafka` + dependencyManagement entry |
| `core/.../feature/delivery/Delivery.java`, `ParsedDelivery.java`, `DeliveryHandler.java` | domain value with `parse()`, Handler (no Avro) |
| `inbound-kafka/pom.xml` | `quarkus-apicurio-registry-avro`; `quarkus-maven-plugin` goal `generate-code`; junit + assertj for the compat test |
| `inbound-kafka/src/main/avro/DeliveryNotification.avsc` | consumer's schema, v2 |
| `inbound-kafka/.../feature/delivery/DeliveryNotificationReceiver.java` | Receiver with `parse()` |
| `inbound-kafka/.../feature/delivery/DeliveryNotificationDeserializer.java` | Apicurio deserializer, reader schema pinned |
| `inbound-kafka/.../cross/messaging/SchemaRegistryFailureHandler.java` | registry outage: retry, then stop |
| `inbound-kafka/src/test/resources/avro-history/DeliveryNotification-v1.avsc` | committed prior version |
| `inbound-kafka/src/test/java/.../DeliveryNotificationCompatibilityTest.java` | offline compatibility check |
| `external-inbound-kafka/` (new) | surrogate `org.acme.shop.external.supplier.SupplierDeliveries`, schema v1 as resource |
| `app-server/pom.xml` | depends on `external-inbound-kafka` |
| `app-server/src/main/resources/application.properties` | channels `supplier-deliveries-out`, `deliveries-in`, DLQ, failure handler |
| `app-server/src/test/java/.../devsupport/AvroArchitectureTest.java` | new architecture test |
| `ArchitectureTest`, `KafkaConventionsTest`, `ValidationArchitectureTest` | import option that skips `org.acme.shop.external` |
| `app-server/src/test/java/.../feature/delivery/*Test.java` | result-table tests, outage test |

Receiver (excerpt):

```java
@Incoming("deliveries-in")
@Blocking
@Retry(maxRetries = 3, delay = 1, delayUnit = ChronoUnit.SECONDS, abortOn = UnprocessableMessageException.class)
public void receive(DeliveryNotification message) {
    LOG.infof("DELIVERY_RECEIVED %s", message == null ? "null payload (tombstone)" : message);
    rejectUnprocessable(message);
    switch (Delivery.parse(message.getProductName(), message.getQuantity())) {
        case Delivery delivery -> deliveryHandler.receive(delivery);
        case ParsedDelivery.Invalid invalid -> LOG.warnf("DELIVERY_INVALID %s: %s", message, ...);
    }
}
```

Deserializer (excerpt):

```java
public class DeliveryNotificationDeserializer extends AvroKafkaDeserializer<DeliveryNotification> {
    private static final SpecificData SPECIFIC_DATA = new SpecificData(DeliveryNotification.class.getClassLoader());
    @Override
    public void configure(Map<String, ?> configs, boolean isKey) {
        super.configure(configs, isKey);
        ((AvroDeserializer<DeliveryNotification>) delegatedDeserializer).setAvroDatumProvider(new ReaderSchemaProvider());
    }
    // ReaderSchemaProvider.createDatumReader(writerSchema) =
    //   new SpecificDatumReader<>(writerSchema, DeliveryNotification.getClassSchema(), SPECIFIC_DATA)
}
```

Consumer config (excerpt):

```properties
mp.messaging.incoming.deliveries-in.value.deserializer=org.acme.shop.feature.delivery.DeliveryNotificationDeserializer
mp.messaging.incoming.deliveries-in.value-deserialization-failure-handler=schema-registry-failure-handler
mp.messaging.incoming.deliveries-in.fail-on-deserialization-failure=false
mp.messaging.incoming.deliveries-in.failure-strategy=dead-letter-queue
mp.messaging.incoming.deliveries-in.dead-letter-queue.topic=deliveries-dlq
mp.messaging.incoming.deliveries-in.dead-letter-queue.value.serializer=io.apicurio.registry.serde.avro.AvroKafkaSerializer
%test.schema-registry-failure-handler.backoff=100ms
```

Architecture test (excerpt; three rules):

```java
classes().that().areAnnotatedWith("org.apache.avro.specific.AvroGenerated")
    .should(be(RESIDE_IN_TECHNOLOGY_MODULE)) ...
noClasses().that(not(RESIDE_IN_TECHNOLOGY_MODULE))
    .should().dependOnClassesThat().resideInAPackage("org.apache.avro..")
    .orShould().dependOnClassesThat().areAnnotatedWith(AVRO_GENERATED) ...
noClasses().that().haveSimpleNameEndingWith("Handler").or().haveSimpleNameEndingWith("SPI")
    .should().dependOnClassesThat().areAnnotatedWith(AVRO_GENERATED) ...
```

Checked that it bites: a schema placed in `core/src/main/avro` (plus quarkus-avro and `generate-code` in core) and a
Handler method taking the generated class failed all three rules (then reverted). The Maven module graph already
keeps the inbound module's generated class out of core; the realistic leak is a schema put into core so inbound and
outbound can share it, and that is what the first rule catches.

Offline compatibility check: `SchemaCompatibility.checkReaderWriterCompatibility`, current (the generated class's
schema) against every committed version in `avro-history/`, both directions: COMPATIBLE. Negative case (new field
`supplierId` without default): INCOMPATIBLE, `READER_FIELD_MISSING_DEFAULT_VALUE`. No registry needed; 0.17 s.

## Demo workarounds on Quarkus 4

| Workaround | Quarkus 3.40.1.2 (Apicurio serde 3.1.7, registry image 3.1.7) | Quarkus 4.0.2 (serde 3.3.6, registry image 3.3.1) |
|---|---|---|
| Own deserializer with pinned reader schema instead of `apicurio.registry.use-specific-avro-reader=true` | **still needed**: with the stock deserializer every valid message went to the DLQ, reason `Error getting schema [org.acme.shop.feature.delivery.DeliveryNotification]: org.acme.shop.feature.delivery.DeliveryNotification` (class lookup fails); all 5 tests failed | **still needed**: same failure, same DLQ reason |
| avro-maven-plugin instead of quarkus-avro codegen | **not needed**: `quarkus-maven-plugin:generate-code` in `inbound-kafka` generates the class | **not needed**: same pom builds |
| `SchemaRegistryFailureHandler` (registry outage) | needed, works unchanged | Avro tests green (outage test included) |

The Quarkus 4.0.2 check was a bump of `quarkus.platform.version` only (branch `try-quarkus-4` of the generated
project, not copied here). All Avro tests passed with the own deserializer; three unrelated tests failed
(`ReservationReceiverTest`: rejects_objectWhereAValueBelongs_withItsPointer, rejects_invalidJson_asInvalidInput,
rejects_topLevelArray_withPointerToTheWholeBody, the JSON API's error pointers), so the Scaffolder's output is not yet
Quarkus-4-clean on its own. Not investigated.

## Timings

`./mvnw -B verify`, same machine, warm Maven repository, images already pulled.

| | Wall | Maven total | app-server module | inbound-kafka module | Tests |
|---|---|---|---|---|---|
| Baseline run 1 | 25.3 s | 24.5 s | 21.4 s | 0.23 s | 89 (core 38, app-server 51) |
| Baseline run 2 | 21.4 s | 20.7 s | 18.9 s | | 89 |
| Avro run 1 | 42.9 s | 42.1 s | 38.6 s | 1.81 s | 101 (core 38, inbound-kafka 3, app-server 60) |
| Avro run 2 | 42.5 s | 41.8 s | 38.4 s | 1.66 s | 101 |

Delta: about +17 to +21 s, roughly double. Where it goes:

| Item | Cost |
|---|---|
| `DeliveryRegistryOutageTest` (own `@TestProfile`: second Quarkus start with a second set of Dev Services containers, 3 s wait, 3 s DLQ poll) | 11.1 s |
| `DeliveryNotificationReceiverTest` (5 tests) | 5.8 s (JSON `OrderMessageReceiverTest`, 4 tests: 5.7 s) |
| First Quarkus test start (Dev Services: Kafka + Apicurio) | 4.7 s -> 7.1 s |
| Apicurio Dev Services container start | 1.55-1.58 s on 3.1.7 (Kafka 0.45 s, in parallel); 1.7-1.9 s on 3.3.1. First run on 4.0.2 with an image pull: 50 s Quarkus start |
| `inbound-kafka` module (codegen, compile, compat test) | 0.23 s -> 1.7-1.8 s |
| `AvroArchitectureTest` (3 rules, own import) | 0.06-0.08 s |
| `DeliveryNotificationCompatibilityTest` | 0.17 s |

Without the outage test the channel costs about +6 to +7 s per verify. The outage test is the expensive part because
it needs its own profile; folding it into the main profile (or a plain unit test of the handler) would save most of
it. Not tried.

## Surprises

- The Scaffolder's architecture tests do not skip `<root>.external`: an External surrogate with an `Emitter` fails
  `KafkaConventionsTest.only_outbound_services_send_messages`. Fixed here with an `ImportOption` in three tests, as
  docs/architecture/quarkus-maven.md describes. `ArchitectureTest` passed only because its module regex needs a `/`
  before `inbound-`, so `external-inbound-kafka` happened not to match.
- quarkus-avro adds `"avro.java.string":"String"` to the generated class's schema. A producer that registers from the
  generated class therefore registers a schema whose text differs from the `.avsc` file (unverified whether Apicurio
  then makes a new version or matches by canonical form).
- The surrogate needs the same namespace (`org.acme.shop.feature.delivery`) as the consumer's schema: Avro resolution
  matches records by full name. The supplier's real schema would carry its own namespace; then the reader schema
  needs an alias. Not tried.
- Unknown schema id: the DLQ reason is the class name `ProblemDetails`, not the 404 text.
- Apicurio's own resolver logs `Cache load failed after 0 retries` with a full stack trace for each attempt; noisy in
  test output.
- With `use-specific-avro-reader=true` the failure is silent apart from the DLQ: no ERROR in the log, every good
  message is dead-lettered. A team that tries the documented property loses all traffic to the DLQ.

## Open points (unverified)

- Whether `use-specific-avro-reader=true` also fails in prod mode (packaged jar), or only under the test class loader.
  Only tests were run.
- A project that both produces and consumes on the channel needs the generated class in `inbound-kafka` and
  `outbound-kafka`. Generating it twice puts the same class name in two JARs on app-server's class path. Where the
  schema lives then (one Technology module the other depends on is forbidden; a `lib-kafka` module holds only `cross`
  code) is open. Outbound writing the generated class was not built.
- Whether the compatibility check should also run against the registry (Apicurio's compatibility rule) in CI; only
  the offline check was built.
- Dev mode (`quarkus:dev`) with the surrogate was not run.
