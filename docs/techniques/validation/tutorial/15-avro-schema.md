# Step 15: A schema on the wire

## Where you are

Part 2 is done. Every Kafka topic carries JSON. A Jackson deserializer turns it into a raw record, records it can't
read go to the dead-letter topic ([step 7](07-broken-messages.md)), and `parse()` checks the values
([step 4](04-sealed-parse-result.md)). The HTTP side has its own structure checks
([step 11](11-json-structure-errors.md)), and business rules sit in the core
([step 14](14-business-rules.md)).

This step leaves the fruit example. The demo tried a schema on one channel only, **bakery deliveries**
(topic `bakery-deliveries`). It works the same as fruit: a supplier announces a product and a
quantity, and the inventory goes up.

## The problem

The contract between the supplier and you is implicit. It exists only as a Java record on your side:

```java
public record RawBakeryDelivery(String productName, int quantity) {}
```

The supplier can't check its messages against that record. If it renames `quantity` to `amount`,
you find out at runtime, one broken delivery at a time. Some mistakes don't even fail: with a
primitive `int`, a missing `quantity` deserializes to `0` (Jackson's default), and `parse()` then
reports "must be greater than or equal to 1" about a field that was never sent.

The usual answer is a **schema**, kept in a **schema registry**. The producer serializes against
it, and the consumer deserializes against it. Avro is the common choice for Kafka.

## The change

**1. The supplier owns the schema.** It lives in the supplier's module (in this project a stub,
`external-outbound-soap`), at `src/main/resources/avro/DeliveryNotification.avsc`:

```json
{
  "type": "record",
  "name": "DeliveryNotification",
  "namespace": "com.acmebakery.delivery",
  "fields": [
    {"name": "productName", "type": "string"},
    {"name": "quantity", "type": "int"}
  ]
}
```

The name is `DeliveryNotification`, not `BakeryDelivery`: that is already the domain record, and the
Receiver needs both.

**2. The consumer copies it at build time and generates a class from the copy.** No Maven
dependency on the supplier, only the file. In `inbound-kafka/pom.xml`, two plugins in
`generate-sources`, in this order:

```xml
<plugin>
  <artifactId>maven-resources-plugin</artifactId>
  <executions>
    <execution>
      <id>copy-supplier-schemas</id>
      <phase>generate-sources</phase>
      <goals><goal>copy-resources</goal></goals>
      <configuration>
        <outputDirectory>${project.build.directory}/avro</outputDirectory>
        <resources>
          <resource>
            <directory>${project.basedir}/../external-outbound-soap/src/main/resources/avro</directory>
            <includes><include>DeliveryNotification.avsc</include></includes>
          </resource>
        </resources>
      </configuration>
    </execution>
  </executions>
</plugin>
<plugin>
  <groupId>org.apache.avro</groupId>
  <artifactId>avro-maven-plugin</artifactId>
  <version>${avro.version}</version>   <!-- the Avro version of the Quarkus BOM -->
  <executions>
    <execution>
      <id>generate-supplier-schemas</id>
      <phase>generate-sources</phase>
      <goals><goal>schema</goal></goals>
      <configuration>
        <sourceDirectory>${project.build.directory}/avro</sourceDirectory>
        <stringType>String</stringType>
      </configuration>
    </execution>
  </executions>
</plugin>
```

**3. The Receiver hardly changes.** It takes the generated class instead of the raw record, and
calls the same `parse()`:

```java
import com.acmebakery.delivery.DeliveryNotification;

@Incoming("bakery-deliveries")
@RunOnVirtualThread
@Retry(maxRetries = 3, delay = 1, delayUnit = ChronoUnit.SECONDS, abortOn = UnprocessableMessageException.class)
public void receive(DeliveryNotification message) {
    logReceived(message);
    validated(message).ifPresent(inventoryHandler::updateBakeryAmount);
}

private Optional<BakeryDelivery> validated(DeliveryNotification message) {
    rejectUnprocessable(message);   // a tombstone is still null
    return switch (BakeryDelivery.parse(message.getProductName(), message.getQuantity())) {
        case ParsedBakeryDelivery.Invalid invalid -> { /* audit-log INVALID */ yield Optional.empty(); }
        case BakeryDelivery delivery -> Optional.of(delivery);
    };
}
```

**4. The channel uses the registry's serializers.** `quarkus-apicurio-registry-avro` brings
Apicurio's serdes, and Dev Services starts an Apicurio registry next to Kafka in dev and test. The
supplier registers its schema; the id of the schema travels in front of the payload (one magic
byte, 4 bytes of id):

```properties
mp.messaging.outgoing.bakery-deliveries-out.value.serializer=io.apicurio.registry.serde.avro.AvroKafkaSerializer
mp.messaging.outgoing.bakery-deliveries-out.apicurio.registry.auto-register=true

mp.messaging.incoming.bakery-deliveries.value.deserializer=org.svenehrke.triptychdemo.feature.bakery.DeliveryMessageDeserializer
mp.messaging.incoming.bakery-deliveries.fail-on-deserialization-failure=false
mp.messaging.incoming.bakery-deliveries.failure-strategy=dead-letter-or-fail-stop
mp.messaging.incoming.bakery-deliveries.dead-letter-queue.topic=bakery-deliveries-dlq
mp.messaging.incoming.bakery-deliveries.dead-letter-queue.value.serializer=io.apicurio.registry.serde.avro.AvroKafkaSerializer
```

The DLQ lines are the ones from [step 8](08-transient-failures.md), unchanged.

### Detour: why your own deserializer

Apicurio can create the generated class by itself (`apicurio.registry.use-specific-avro-reader=true`).
Under `@QuarkusTest` every message then went to the DLQ, with "`DeliveryNotification` cannot be
cast to `SpecificRecord`". Apicurio looks the class up by the writer schema's name, through the
thread's context class loader, and on the Kafka consumer thread that is the JVM's class loader, not
Quarkus's. So the class exists twice, and the two copies don't match.

A small subclass pins the reader schema, and the class loader, explicitly:

```java
public class DeliveryMessageDeserializer extends AvroKafkaDeserializer<DeliveryNotification> {

    private static final SpecificData SPECIFIC_DATA = new SpecificData(DeliveryNotification.class.getClassLoader());

    @Override
    public void configure(Map<String, ?> configs, boolean isKey) {
        super.configure(configs, isKey);
        ((AvroDeserializer<DeliveryNotification>) delegatedDeserializer).setAvroDatumProvider(new ReaderSchemaProvider());
    }

    private static final class ReaderSchemaProvider implements AvroDatumProvider<DeliveryNotification> {
        @Override
        public DatumReader<DeliveryNotification> createDatumReader(Schema writerSchema) {
            // writer schema: from the registry, by the id in the message; reader schema: our copy
            return new SpecificDatumReader<>(writerSchema, DeliveryNotification.getClassSchema(), SPECIFIC_DATA);
        }
        // createDatumWriter: unsupported (deserializer only); toSchema: data.getSchema()
    }
}
```

That is clearer anyway: the reader schema is your copy, and Avro resolves the supplier's writer
schema against it.

### Detour: why the stub doesn't generate a class too

The supplier stub could generate `DeliveryNotification` from its own file. But the stub runs in the
same JVM as your app, so there would be two classes with the same name in two JARs; the build's
`banDuplicateClasses` check rejects that. Giving your copy another name breaks Avro's lookup by the
writer schema's name. So the stub sends a `GenericRecord` built from its file:

```java
GenericRecord notification = new GenericData.Record(SCHEMA);   // parsed from avro/DeliveryNotification.avsc
notification.put("productName", productName);
notification.put("quantity", quantity);
emitter.send(notification);
```

A real supplier runs in its own JVM and doesn't have this problem.

### Detour: does the schema prove that the producer used it?

No. Kafka stores bytes, and the deserializer reads whatever schema id the message names. A producer
can send JSON, hand-made bytes, or a valid id with a payload that doesn't match it. Some commercial
brokers can check the id on the broker side, but not the payload.

What the consumer *can* rely on comes from its own deserialization: a message that decodes against
the writer schema and resolves against your reader schema has every field, with the right type. Bytes
that don't decode fail there, and go to the DLQ:

| Message | Result |
|---|---|
| Plain JSON (producer ignored the schema) | DLQ: `artifact reference cannot be null` |
| Unknown schema id | DLQ: the registry answers 404 |
| Tombstone | DLQ via `UnprocessableMessageException`, as before |
| Schema-conforming, `quantity = -5` | `parse()` → audit-log `INVALID`, next message |

The last row is the important one. A schema says "int"; it can't say "at least 1" or "not blank".
`parse()` stays exactly as it is.

## What you gained

- **An explicit contract.** The schema is a file the supplier owns, and the registry knows every
  version of it. A supplier that uses the schema finds structural mistakes before it sends.
- **Structure moves out of the raw record.** No `RawBakeryDelivery` and no Jackson deserializer for
  this channel; the generated class is the wire type.
- **Nothing else changes.** Same `parse()`, same Receiver shape, same DLQ for what can't be read.
  An integration test sends each row of the table above to a test topic.

Why it is done this way, and the alternatives (an in-memory `mock://` registry, Avro without a
registry, a shared schema module), is in
[Kafka with validation, "With a schema"](../../../technologies/kafka/validation.md#with-a-schema-avro).

## What is still wrong

The deserializer now needs the registry to read a message. Stop the registry and send a valid
delivery: it goes to the dead-letter topic. During an outage, every delivery would, although
nothing is wrong with any of them. That is step 8's problem again, one layer lower.

---

← [Step 14](14-business-rules.md) · [Overview](README.md) · [Step 16](16-registry-outage.md) →
