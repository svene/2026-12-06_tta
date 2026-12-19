# Step 17: Recap

You started with Receivers that passed `(String, int)` straight into the core
([step 1](01-no-validation.md)). This is where you ended up.

## The pattern

For every domain value `Xxx` that comes from outside:

```java
public sealed interface ParsedXxx permits Xxx, ParsedXxx.Invalid {
    record Invalid(Set<ConstraintViolation<Xxx>> violations) implements ParsedXxx {}
}

public record Xxx(@NotBlank String productName, @Min(1) @Max(2000) int quantity) implements ParsedXxx {

    private static final Constructor<Xxx> CANONICAL_CONSTRUCTOR = declaredConstructor(Xxx.class, String.class, int.class);

    /** For trusted data only - throws on a violation. */
    public Xxx {
        var violations = validate(productName, quantity);
        if (!violations.isEmpty()) throw new IllegalArgumentException(violations.iterator().next().getMessage());
    }

    /** For untrusted input. */
    public static ParsedXxx parse(String productName, int quantity) {
        var violations = validate(productName, quantity);
        return violations.isEmpty() ? new Xxx(productName, quantity) : new ParsedXxx.Invalid(violations);
    }

    private static Set<ConstraintViolation<Xxx>> validate(String productName, int quantity) {
        return validateParameters(CANONICAL_CONSTRUCTOR, productName, quantity);
    }
}
```

Today you write only a part of this. `ParsedXxx`, the checks and the body of `parse()` are the same in
every Domain value, so an annotation processor generates them from the record, and
`ConstructorValidation` comes from a library:

```java
@DomainValue
public record Xxx(@NotBlank String productName, @Min(1) @Max(2000) int quantity) implements ParsedXxx {

    /** For trusted data only - throws on a violation. */
    public Xxx {
        XxxConstraints.requireValid(productName, quantity);
    }

    /** For untrusted input. */
    public static ParsedXxx parse(String productName, int quantity) {
        return XxxConstraints.parse(productName, quantity);
    }
}
```

The steps show the long form, because it is what the generated code does. How to set the processor
up: [Validation with Quarkus, "The domain value"](../quarkus.md#the-domain-value).

Plus, where input arrives as text, a never-invoked `private Xxx(String, String)` constructor with
`@Pattern(message = "must be a number")` and a `parse(String, String)` overload
([step 12](12-html-form-text.md)). A JSON API reads its body into a Text wire type and calls the
same overload ([step 11](11-json-structure-errors.md)), though the contract still promises a number.
And for a list, an aggregate whose `parse()` takes the parsed
items and is all-or-nothing ([step 13](13-multi-item-purchase.md)).

Every Receiver looks the same:

```java
switch (Xxx.parse(...)) {
    case ParsedXxx.Invalid invalid -> /* depends on the boundary */;
    case Xxx xxx -> handler.doSomething(xxx);
}
```

The core and the outbound ports take `Xxx`, never the primitives. An ArchUnit test keeps inbound
adapters from calling the constructor ([step 6](06-enforcing-parse.md)).

That holds on the Avro channel, too ([step 15](15-avro-schema.md)): the schema replaces the raw
record and the Jackson deserializer, not `parse()`. A schema says "int", not "at least 1".

## Layers × boundaries

What happens to each kind of bad input, at each boundary:

| Layer | Example | Kafka consumer | JSON API | HTML form |
|---|---|---|---|---|
| **Transport** | invalid JSON; on Kafka also `"quantity": "abc"` | dead-letter topic (SmallRye) | `400`, resource-local exception mapper | — (everything is text) |
| | Avro channel: not Avro, unknown schema id | dead-letter topic (SmallRye) | — | — |
| | tombstone, `"items": null` | `UnprocessableMessageException` → dead-letter topic | — | — |
| | database down | `@Retry`, then stop the channel without committing | `500` | `500` |
| | Avro channel: schema registry down | `SchemaRegistryFailureHandler`: retry, then stop the channel without committing | — | — |
| **Structure** | missing body or field | JSON: covered by the transport row; Avro: the schema | Text wire type: the domain row, except a missing body or list (`400` from `structureErrors()`) | — |
| **Domain constraints** | blank name, quantity `-5`, `"abc"` in a form or a Text wire type | audit-log `INVALID`, next message | `400` from the `Invalid` branch | `400` HTML fragment below the form |
| **Business rules** | not enough stock | cashpoint: sell, cap at 0, log `STOCK_DISCREPANCY` | `409 Conflict` | shop page with `409` and the shortages |

Read the table by rows to see one layer handled at different boundaries, and by columns to see one
Receiver deal with every layer. The domain-constraints row is the only one that is the same
mechanism everywhere; only the reaction differs, and it differs for one reason: whether someone is
waiting for the answer.

## Rejected alternatives

| Alternative | Why it was dropped | Step |
|---|---|---|
| A check in each Handler method | Repeated in every method, easy to forget | [1](01-no-validation.md) |
| An interface with a hidden `FruitDeliveryImpl` | Twice the types, Jackson annotations in the core | [3](03-optional-parse.md) |
| `Optional<Xxx>` from `parse()` | Loses the reason; drops the message silently | [3](03-optional-parse.md) |
| A `Valid` wrapper / a generic `Parsed<T>` | The record's constructor already guarantees validity; a generic `Valid` can't stop `new Valid<>(unchecked)` | [4](04-sealed-parse-result.md) |
| `ParsedXxx` nested inside `Xxx` | javac: cyclic inheritance | [4](04-sealed-parse-result.md) |
| `validateValue` per property name | The names drift from the record's components | [5](05-bean-validation.md) |
| `@Valid` on a Kafka `@Incoming` method | Not supported by Quarkus | [5](05-bean-validation.md) |
| `@Deprecated` on the constructor | Only a warning; and the constructor isn't deprecated | [6](06-enforcing-parse.md) |
| `failure-strategy=dead-letter-queue` alone | Sends transient failures to the DLQ too | [8](08-transient-failures.md) |
| `@Valid` on the HTTP request record | The constraints exist twice | [9](09-http-declarative-valid.md) |
| Deserializing JSON directly into the domain record | Validation failures become `500`s | [10](10-http-same-parse.md) |
| `Invalid(List<String>)`, or a third case `Unparseable`, for text input | Loses path and value / every `switch` must handle a case it can't get | [12](12-html-form-text.md) |
| Stock as a `ConstraintViolation` | Depends on state; must be decided atomically; it is a `409`, not a `400` | [14](14-business-rules.md) |
| A shared `Validated<T>` helper for the HTTP Receivers | More types and plumbing than the two-branch `switch` it would replace | — |
| Constraints in the Avro schema instead of `parse()` | Avro has types, not value constraints; and the producer may not use the schema at all | [15](15-avro-schema.md) |
| `apicurio.registry.use-specific-avro-reader` | Finds the generated class through the wrong class loader under `@QuarkusTest`; every message ends up in the DLQ | [15](15-avro-schema.md) |
| A generated class on the supplier side too (or a shared schema module) | Duplicate classes in the one app JVM; the supplier owns the schema, you copy it | [15](15-avro-schema.md) |
| An in-memory `mock://` registry, or Avro without a registry | One JVM only / no central contract and no compatibility check | [15](15-avro-schema.md) |
| Telling a registry outage apart in `DeadLetterOrFailStop` | It only gets the exception message, so it would match strings | [16](16-registry-outage.md) |

The last one never made it into a step. Once the Kafka Receivers had a small `validated(message)`
helper returning `Optional<Xxx>`, the same was considered for the HTTP Receivers: a sealed
`Validated<T>` = `Valid(T) | Rejected(Response)`. Making it generic over seven commodities needed
either seven copies or a common marker interface plus a cast, which loses the compiler's
exhaustiveness check. For a `switch` with two short branches, that wasn't worth it.

## Where to read on

- [Validation](../README.md): the concept page of the finished Technique, with its rules and
  trade-offs; [Validation with Quarkus](../quarkus.md) for the code.
- [Kafka: Unprocessable and invalid messages](../../../technologies/kafka/README.md#unprocessable-and-invalid-messages):
  poison pills, dead-letter topics, transient failures and replaying, independent of any project;
  [Kafka with validation](../../../technologies/kafka/validation.md) for the invalid branch.
- [HTTP JSON API with validation](../../../technologies/http-jsonapi/validation.md) and
  [HTTP JSON view models with validation](../../../technologies/http-json-vm/validation.md): the
  `400` on each HTTP boundary.
- [ADR 0003](../../../adr/0003-http-errors-are-problem-details.md): why a JSON API now answers
  RFC 9457 problem details instead of the message array these steps built.
- [ADR 0011](../../../adr/0011-domain-values-generated-from-a-shared-library.md): why the Domain
  values are generated now.

---

← [Step 16](16-registry-outage.md) · [Overview](README.md)
