# Validation for a new feature

Step by step, what to do about input validation when you add a feature to a TTA project. It shows the current state only. The concept and its rules are on the [concept page](README.md); the [tutorial](tutorial/README.md) takes you there from no validation, step by step. Each step first says what to do in any Technology, then how a Quarkus + Maven project does it.

The running example is a new commodity, **flowers**: suppliers announce `FlowerDelivery`s on a Kafka topic, and an administrator places `FlowerOrder`s through a JSON API and an HTML form. In an existing project, copy a feature of the same shape and rename it; the snippets show what matters.

> Untrusted input enters the core only through `Xxx.parse(…)`, which returns either a valid `Xxx` or a `ParsedXxx.Invalid`. The Receiver switches over the result; only the invalid branch differs by boundary.

```mermaid
flowchart LR
    S1["1 domain value<br/>+ ParsedXxx"] --> S2["2 Handler / SPI<br/>take Xxx"] --> S3["3 a Receiver<br/>per boundary"] --> S4["4 build"] --> S5["5 tests"]
```

## 1. Core: the domain value and its parse result

Two files in core, in the feature slice (`feature.flower`) or, if several features share the value, in a cross slice (`cross.<concern>`):

- **`ParsedFlowerOrder`**, the sealed result: the domain value, or `Invalid` with every violation. A file of its own; nested inside the record it would be cyclic inheritance.
- **`FlowerOrder`**, the domain value: its constraints as declarations on its components, declared once; a constructor that throws, for [Trusted data](../../../GLOSSARY.md#validation) only; and a static `parse()` that returns the sealed result.

With Quarkus (Bean Validation, the plumbing from [Validation with Quarkus](quarkus.md#the-shared-plumbing)):

```java
public sealed interface ParsedFlowerOrder permits FlowerOrder, ParsedFlowerOrder.Invalid {
    record Invalid(Set<ConstraintViolation<FlowerOrder>> violations) implements ParsedFlowerOrder {}
}
```

```java
public record FlowerOrder(@NotBlank String productName, @Min(1) @Max(2000) int quantity) implements ParsedFlowerOrder {

    private static final Constructor<FlowerOrder> CANONICAL_CONSTRUCTOR = declaredConstructor(FlowerOrder.class, String.class, int.class);

    /** For trusted data only: throws on a violation. Untrusted input uses parse(); enforced by the architecture test. */
    public FlowerOrder {
        Set<ConstraintViolation<FlowerOrder>> violations = validate(productName, quantity);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
    }

    public static ParsedFlowerOrder parse(String productName, int quantity) {
        Set<ConstraintViolation<FlowerOrder>> violations = validate(productName, quantity);
        return violations.isEmpty()
            ? new FlowerOrder(productName, quantity)
            : new ParsedFlowerOrder.Invalid(violations);
    }

    private static Set<ConstraintViolation<FlowerOrder>> validate(String productName, int quantity) {
        return validateParameters(CANONICAL_CONSTRUCTOR, productName, quantity);
    }
}
```

`declaredConstructor` and `validateParameters` come from `ConstructorValidation` (core, `cross.validation`). Change the components and update the parameter types in `declaredConstructor(…)` too: a mismatch fails when the class is loaded.

Variants:

- **Text input** (a form field, a field of a Text wire type): a text overload `parse(String, String)` that checks the text is a number and then delegates to `parse(String, int)`. With Quarkus, a never-called private constructor `FlowerOrder(String, String)` carries `@NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number")` on the quantity; the full code is in [Validation with Quarkus: The domain value](quarkus.md#the-domain-value). Rules: [Text input](README.md#text-input).
- **A list of items, all or nothing**: parse each item, then an aggregate `parse(List<ParsedItem>)` that is valid only if every item is ([Lists](README.md#lists); the demo's `Purchase` and `PurchaseItem`).
- **Other component types** work the same way, e.g. a nested domain value constrained `@NotNull` (the demo's `@NotNull Replenished location` in `StockRequest`).

## 2. Core: Handlers and SPIs take the domain value

```java
public void order(FlowerOrder flowerOrder) { … }      // FlowersHandler
void placeOrder(FlowerOrder flowerOrder);              // FlowerSupplierSPI
```

Never `(String productName, int quantity)`. Only the outbound adapter unpacks the value, at the last step, into its own wire type.

A check that depends on the current state (enough stock, a request still pending) is **not** validation. The Handler decides it after `parse()` and returns a sealed outcome, such as `PurchaseOutcome` = `Completed | Rejected(…)`. HTTP answers it with `409`, not `400` ([Business rules are not validation](README.md#business-rules-are-not-validation)).

## 3. Receivers: one per boundary

Every Receiver first logs `<OP>_RECEIVED` with the raw input (HTTP: only for requests that change state), then parses ([Logging](README.md#logging)). What happens in the invalid branch depends on whether a caller is waiting ([Each boundary decides the invalid branch](README.md#each-boundary-decides-the-invalid-branch)). The demo logs receipt through the audit log, as `"<Receiver>: …_RECEIVED"`.

### Kafka

Nobody waits for a message, so an invalid one is logged and skipped. A message that cannot be read at all is an [Unprocessable message](../../../GLOSSARY.md#messaging) and goes to the [Dead-letter topic](../../../GLOSSARY.md#messaging); any other failure is a [Transient failure](../../../GLOSSARY.md#messaging), retried, then the channel stops without committing. Rules and the Scaffolder's Receiver: [Kafka with validation](../../technologies/kafka/validation.md).

With Quarkus, a bare wire record (`RawFlowerDelivery(String productName, int quantity)`) and a Receiver:

```java
@Incoming("flower-deliveries")
@RunOnVirtualThread
@Retry(maxRetries = 3, delay = 1, delayUnit = ChronoUnit.SECONDS, abortOn = UnprocessableMessageException.class)
public void receive(RawFlowerDelivery message) {
    logReceived(message);   // FLOWER_DELIVERY_RECEIVED; a tombstone is logged as "null payload (tombstone)"
    validated(message).ifPresent(inventoryHandler::updateFlowerAmount);
}

private Optional<FlowerDelivery> validated(RawFlowerDelivery message) {
    if (message == null) throw new UnprocessableMessageException("null payload (tombstone)");   // → Dead-letter topic
    return switch (FlowerDelivery.parse(message.productName(), message.quantity())) {
        case ParsedFlowerDelivery.Invalid invalid -> {
            auditLog.log("FlowerDeliveryReceiver: INVALID", "%s, %d: %s".formatted(…));
            yield Optional.empty();   // nobody to reject to: log and keep consuming
        }
        case FlowerDelivery delivery -> Optional.of(delivery);
    };
}
```

In the assembly module's `application.properties`, copy an existing channel's block. These lines are the validation-relevant ones:

```properties
mp.messaging.incoming.flower-deliveries.fail-on-deserialization-failure=false
mp.messaging.incoming.flower-deliveries.failure-strategy=dead-letter-or-fail-stop
mp.messaging.incoming.flower-deliveries.dead-letter-queue.topic=flower-deliveries-dlq
mp.messaging.incoming.flower-deliveries.dead-letter-queue.value.serializer=io.quarkus.kafka.client.serialization.ObjectMapperSerializer
```

So messages that do not deserialize, and `UnprocessableMessageException`s, go to the Dead-letter topic; any other exception is retried and then stops the channel without committing. `dead-letter-or-fail-stop` is the demo's own strategy; the Scaffolder uses the standard `dead-letter-queue`. Why, and the thread choice (`@RunOnVirtualThread` or `@Blocking`): [Kafka with Quarkus: The DLQ mechanics](../../technologies/kafka/quarkus.md#the-dlq-mechanics).

**If the supplier sends Avro** with a schema in a registry, copy an Avro channel instead (the demo's `bakery-deliveries`). The Receiver and its `parse()` stay exactly as above; only the message type (generated from a copy of the supplier's schema), the deserializer and the configuration change. Keep `value-deserialization-failure-handler=schema-registry-failure-handler`: without it, every message goes to the Dead-letter topic while the registry is down. A schema checks structure only, so the domain constraints are still needed. Details: [Kafka with validation: With a schema](../../technologies/kafka/validation.md#with-a-schema-avro); how it came about: [history 15 and 16](tutorial/15-avro-schema.md).

### JSON API

The client waits, so invalid input is a `400` with the violations, as [Problem details](../../../GLOSSARY.md#http-errors) ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)). The wire type is **bare**: no constraints, no `@Valid`. A missing field must be reported as missing, not as a domain violation of its default value. Use a Text wire type ([why](README.md#typed-or-text-wire-type)): every value field is a `String`, and the text overload of `parse()` checks it. With the alternative, a Typed wire type, the request record checks its own structure. Rules and the two realisations (the Scaffolder's Text wire type, the demo's Typed wire type): [HTTP JSON API with validation](../../technologies/http-jsonapi/validation.md).

With Quarkus, the recommended way: a request record with every value field as text, and the text overload of `parse()`:

```java
public record FlowerOrderRequest(String productName, String quantity) {
}
```

```java
@POST
@Path("/order-flowers")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public Response orderFlowers(FlowerOrderRequest request) {
    LOG.infof("FLOWERS_ORDER_RECEIVED %s", request);
    if (request == null) return ProblemResponse.invalidInput(LOG, "FLOWERS_ORDER_INVALID", List.of(new FieldViolation(List.of(), "must not be empty")));
    return switch (FlowerOrder.parse(request.productName(), request.quantity())) {
        case ParsedFlowerOrder.Invalid invalid -> ProblemResponse.invalidInput(LOG, "FLOWERS_ORDER_INVALID", FieldViolation.of(invalid.violations()));
        case FlowerOrder order -> {
            flowersHandler.order(order);
            yield Response.noContent().build();
        }
    };
}
```

The alternative, the demo's way (Typed wire type): a request record with a boxed `Integer`, so a missing value stays `null`. The demo's `badRequest` answers a plain array of messages; it predates ADR 0003, so a new API built this way answers problem details through `ProblemResponse` instead:

```java
public record FlowerOrderRequest(String productName, Integer quantity) implements OrderRequest {
    public static List<String> structureErrors(FlowerOrderRequest request) {
        if (request == null) return List.of(BODY_REQUIRED);
        var errors = new ArrayList<String>();
        if (request.productName() == null) errors.add(PRODUCT_NAME_REQUIRED);
        if (request.quantity() == null) errors.add(QUANTITY_REQUIRED);
        return errors;
    }
}
```

```java
@POST
@Path("/order-flowers")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public Response orderFlowers(FlowerOrderRequest request) {
    logReceived("FLOWERS_ORDER_RECEIVED", request);
    var structureErrors = FlowerOrderRequest.structureErrors(request);
    if (!structureErrors.isEmpty()) return badRequest(structureErrors);
    return switch (FlowerOrder.parse(request.productName(), request.quantity())) {
        case ParsedFlowerOrder.Invalid invalid -> badRequest(messagesOf(invalid.violations()));
        case FlowerOrder order -> {
            flowersHandler.order(order);
            yield Response.noContent().build();
        }
    };
}
```

Added to an existing resource class (the demo's `ProductApiReceiver`), the method gets the unreadable-body mappers (and, with a Typed wire type, strict JSON reading) for free. A **new** resource class that accepts JSON bodies needs its own copies of the two `@ServerExceptionMapper` methods, which work only resource-local ([Both: a body that cannot be read](../../technologies/http-jsonapi/validation.md#both-a-body-that-cannot-be-read)); with a Typed wire type also `@CustomDeserialization(StrictJsonReader.class)` on the class. Without them, bad JSON gets Quarkus's default error body instead of problem details, and with a Typed wire type `"5"` is silently accepted as `5`.

### HTML form

The user waits, so invalid input is a `400` with the same problem details as the JSON API; the browser shows each violation at its field. Before that, the browser checks the form itself, with the [Field constraints](../../../GLOSSARY.md#validation) the form's View model carries ([In the browser](README.md#in-the-browser)). A form field is always text: take every field as text and call the text overload of `parse()`. Rules: [HTTP JSON view models with validation](../../technologies/http-json-vm/validation.md).

With Quarkus, take the quantity as `String` (an `int` `@FormParam` fails before the method runs):

```java
public Response orderFlowers(@FormParam("productName") String productName,
                             @FormParam("quantity") String quantity) {
    logReceived("FLOWERS_ORDER_RECEIVED", productName, quantity);
    return switch (FlowerOrder.parse(productName, quantity)) {
        case ParsedFlowerOrder.Invalid invalid ->
            ProblemResponse.invalidInput(LOG, "FLOWERS_ORDER_FORM_INVALID", FieldViolation.of(invalid.violations()));
        case FlowerOrder order -> {
            flowersHandler.order(order);
            yield Response.noContent().header(HtmxHeaders.HX_TRIGGER, UiEventName.FlowersOrdered.name()).build();
        }
    };
}
```

The form's View model gets `FieldConstraints.of(FlowerOrder.class)`, and its template spreads them on the fields, so the browser blocks a quantity of `0` before any request. The demo still answers a `400` [Envelope](../../../GLOSSARY.md#ui) of its own error route and `200` with an empty body on success; that is the way before [ADR 0005](../../adr/0005-form-errors-are-problem-details.md), kept in [How it got here](../../technologies/http-json-vm/validation.md#how-it-got-here).

### Another boundary

For a Technology without a page yet, follow [A new boundary](README.md#a-new-boundary), and write its Technology page.

## 4. Build

A module whose own classes use the constraint library declares it itself, never relying on getting it transitively. With Quarkus and Maven: `quarkus-hibernate-validator` in the module's `pom.xml`, plain scope, not `test`. `core` always has it; a new inbound module that uses `jakarta.validation` needs it too. The compiler keeps parameter names (`-parameters`), or the violations name `arg0`. Details: [Validation with Quarkus: Build](quarkus.md#build).

## 5. Tests

| What | Where | Scaffolder | Demo |
|---|---|---|---|
| `parse()` accepts and rejects; the constructor throws | core | `ReservationTest`, `OrderTest` | `FruitOrderTest`, `FruitDeliveryTest`, `StockRequestTest` |
| JSON API: success, `400` problem details with the exact pointers and details, structure errors | assembly module | `ReservationReceiverTest` | `ProductApiReceiverTest` |
| HTML form: `400` problem details with a pointer per field; the form's Field constraints | assembly module | `ReservationUiTest` | `AdminReceiverTest` (before ADR 0005) |
| Kafka: an invalid message is skipped; an unprocessable one goes to the Dead-letter topic; the next one is still processed | assembly module | `OrderMessageReceiverTest` | `KafkaMalformedMessageTest` (add the channel to `ProbeTopics`) |
| Kafka: a transient failure is retried | assembly module | | `KafkaTransientFailureTest` |

What each test covers: [Testing](README.md#testing), and the Testing section of each Technology page.

Nothing to add to the architecture tests: they find every `Parsed…` type by themselves, and fail the build if an inbound class calls `new FlowerOrder(…)` ([Validation with Quarkus: Enforcement](quarkus.md#enforcement)). In the demo, `entry_points_run_on_virtual_threads` also fails it if `@RunOnVirtualThread` is missing.

## Checklist

- [ ] `Xxx` with its constraints, implementing `ParsedXxx`
- [ ] `ParsedXxx`, sealed, with `Invalid(Set<ConstraintViolation<Xxx>>)`, in its own file
- [ ] validation through the shared constructor validation (`ConstructorValidation`), a throwing constructor, `parse()`
- [ ] a text overload if the input comes from a form or a Text wire type
- [ ] Handler and SPI methods take `Xxx`; a check that depends on state returns a sealed outcome
- [ ] the Receiver logs `<OP>_RECEIVED` first, then switches over `parse()`
- [ ] Kafka: `UnprocessableMessageException` for unprocessable messages, `@Retry` that aborts on it, the dead-letter configuration
- [ ] JSON API: a bare wire type (Text: every value field a `String`; Typed: it reports its structure errors); on a new resource, the two unreadable-body mappers (and, if Typed, the strict reader)
- [ ] HTML form: fields as text, `400` problem details, the form View model's Field constraints spread in its template
- [ ] the constraint library declared in every new module that uses it
- [ ] tests for `parse()`, for each boundary's invalid branch, and for the Dead-letter topic
- [ ] a new boundary: follow [A new boundary](README.md#a-new-boundary) and add its Technology page

## Sources

The supermarket demo @07dadee, [docs/tutorial/validation-new-feature](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/docs/tutorial/validation-new-feature), all of it. The Scaffolder's test names: its [validation templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/validation) @60e0702.
