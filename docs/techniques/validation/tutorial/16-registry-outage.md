# Step 16: The registry is down

## Where you are

The bakery channel carries Avro, and the schema is in a registry
([step 15](15-avro-schema.md)). The deserializer fetches the writer schema by the id in each
message. Records it can't decode go to the dead-letter topic, as on the JSON channels
([step 7](07-broken-messages.md)). Everything else that fails is retried and then stops the channel
([step 8](08-transient-failures.md)).

## The problem

Point the consumer at a registry that isn't there and send a perfectly valid delivery. It goes
to the dead-letter topic, with the reason `Connection refused`.

On a JSON channel, "can't deserialize" always means "the record is broken": a retry gives the same
result, so the DLQ is right. A schema-registry deserializer has a dependency, though. "Can't
deserialize" can now also mean "the registry is down", and that is the database outage of step 8
again: every delivery of the outage lands in the DLQ, and all of them need replaying.

| Deserialization failure | Cause | Will a retry help? |
|---|---|---|
| No magic byte (plain JSON) | the record | No |
| Unknown schema id (registry answers 404) | the record | No |
| Bytes that don't decode | the record | No |
| Connection refused, timeout, registry answers 5xx | the registry | Probably, once it is back |

The obvious place to tell them apart is `DeadLetterOrFailStop`. It doesn't work there: SmallRye
catches the deserializer's exception and later hands the failure strategy a new
`RecordDeserializationException` that carries only the **message** of the original one. You would be
matching strings like `"Connection refused"`.

## The change

SmallRye has a hook that runs around the deserializer and sees the real exception: a
`DeserializationFailureHandler`. This one retries a registry failure a few times, and if it persists,
throws it on. SmallRye then reports a fatal failure and the channel stops without committing, which
is exactly the fail-stop of step 8. Anything else gets SmallRye's default handling, so the record
goes to the DLQ as before:

```java
import com.microsoft.kiota.ApiException;
import io.smallrye.common.annotation.Identifier;
import io.smallrye.mutiny.Uni;
import io.smallrye.reactive.messaging.kafka.DeserializationFailureHandler;
import org.apache.kafka.common.header.Headers;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
@Identifier(SchemaRegistryFailureHandler.IDENTIFIER)
public class SchemaRegistryFailureHandler implements DeserializationFailureHandler<Object> {

    public static final String IDENTIFIER = "schema-registry-failure-handler";

    @ConfigProperty(name = "schema-registry-failure-handler.retries", defaultValue = "3")
    int retries;
    @ConfigProperty(name = "schema-registry-failure-handler.backoff", defaultValue = "500ms")
    Duration backoff;

    @Override
    public Object decorateDeserialization(Uni<Object> deserialization, String topic, boolean isKey, String deserializer,
            byte[] data, Headers headers) {
        return deserialization
            .onFailure(SchemaRegistryFailureHandler::isRegistryUnavailable).retry().withBackOff(backoff).atMost(retries)
            .onFailure(failure -> !isRegistryUnavailable(failure)).recoverWithItem(failure -> {
                // The default: failure headers, null value -> the record goes to the DLQ
                DeserializationFailureHandler.addFailureDetailsToHeaders(deserializer, topic, isKey, headers, data, failure);
                return null;
            })
            .await().indefinitely();
    }

    static boolean isRegistryUnavailable(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof IOException) {
                return true;   // connection refused, timeout
            }
            if (t instanceof ApiException api && api.getResponseStatusCode() >= 500) {
                return true;   // the registry is up, but broken
            }
        }
        return false;          // 404, no magic byte, bytes that don't decode
    }
}
```

`ApiException` is the exception type of Apicurio's REST client; a 404 for an unknown id arrives as
one too, with its status code.

One line on the channel switches it on:

```properties
mp.messaging.incoming.bakery-deliveries.value-deserialization-failure-handler=schema-registry-failure-handler
```

The retry blocks the consumer's poll for a few seconds at most. That is fine as long as it stays
well below Kafka's `max.poll.interval.ms` (5 minutes by default). Tests set the backoff to 100 ms,
like the Receivers' `@Retry` delay.

`DeadLetterOrFailStop` stays as it is: a registry outage never reaches it.

## What you gained

- **A registry outage is a transient failure again.** The valid delivery stays in the topic, the
  channel stops, and after a restart (with the registry back) the consumer starts at that record.
  An integration test points the bakery consumer at a dead registry URL and checks: nothing
  received, nothing in the DLQ, offset not committed. Without the Handler, the same test fails,
  because the delivery is dead-lettered.
- **The decision is made with types, not strings,** and a plain unit test covers it: connection
  error, timeout and 5xx are transient; 404 and undecodable bytes are not.
- **Every row of step 8's table still holds,** with one addition below the deserializer:

| What is wrong | Example | Where it is detected | Reaction |
|---|---|---|---|
| The values break a domain rule | quantity `-5`, blank name | `BakeryDelivery.parse()` | Audit-log `INVALID`, skip, next message |
| The record can't be processed at all | plain JSON, unknown schema id, tombstone | deserializer / `rejectUnprocessable` | Dead-letter topic, next message |
| The registry failed | connection refused, 5xx | `SchemaRegistryFailureHandler` | Retry, then stop the channel without committing |
| Something else outside the record failed | database down | any other exception | `@Retry` 3×, then stop the channel without committing |

The general version of this argument, independent of this project, is in
[Kafka, "Unprocessable and invalid messages"](../../../technologies/kafka/README.md#unprocessable-and-invalid-messages).

## What is still wrong

Nothing that this tutorial is about. The last step puts the whole picture in one table.

---

← [Step 15](15-avro-schema.md) · [Overview](README.md) · [Step 17](17-recap.md) →
