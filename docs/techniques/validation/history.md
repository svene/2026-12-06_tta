# How validation got here

How the [validation Technique](README.md) was arrived at, in 17 steps. Each step fixes the problem the previous one left, and each dropped alternative says why. The steps come from a tutorial written against the supermarket demo; its names (fruit deliveries, fruit orders, purchases, bakery deliveries) are kept as examples only. The finished Technique is on the [concept page](README.md); this page tells why it is that way.

Every step has the same shape: the problem, the change, what it gained, and what is still wrong, which is the next step's problem.

The running example: Kafka **deliveries** (a product name and a quantity) raise the stock. An administrator **orders** from a supplier, through a JSON API and through an HTML form.

## Part 1: Kafka Receivers

### 1. No validation

The Receiver reads the message into a wire record and passes its fields to the Handler: `updateFruitAmount(String, int)`. A quantity of `-5`, a blank name, and `2000000000` all reach the database.

- **Rejected: a check in each Handler.** It is forgotten in one of them, and nothing in the type says whether it ran.
- **The real problem is the type.** `(String, int)` can hold anything.

### 2. A throwing constructor

The wire record (`RawFruitDelivery`) stays as it is. A domain record, `FruitDelivery`, checks its components in its constructor and throws. The Handler takes `FruitDelivery`, so no invalid delivery can reach the core.

**Still wrong:** on Kafka, the exception goes up into the messaging framework, and with the default failure strategy the channel stops. After a restart the same message fails again. An invalid delivery is a normal event, not an error in the code; an exception is the wrong way to report it.

### 3. An optional parse

`parse()` returns an empty optional for invalid input, and the constructor is marked deprecated.

- **Detour, rejected: an interface with a hidden implementation class**, so that only `parse()` can build one. The JSON deserializer must then be told the implementation class, and every type exists twice.
- **Still wrong:** the optional loses the reason (a blank name and a negative quantity look the same); nothing is logged, so a missing delivery cannot be explained; and deprecation is a warning, which does not fail the build.

### 4. A sealed result

"Parse, don't validate": `parse()` returns a sealed `ParsedFruitDelivery`, either the `FruitDelivery` itself or `Invalid` with the reasons (at first a list of strings). The Receiver switches over it exhaustively, logs the invalid case and goes on with the next message.

- **Detour, rejected: a `Valid` wrapper.** A generic `Parsed<T>` with `Valid<T>` cannot stop any code from writing `new Parsed.Valid<>(…)`. A per-type `FruitDelivery.Valid`/`Invalid` with private constructors is sound, but is the same boilerplate for seven commodities. The domain record as the valid case needs neither.
- **Rejected: nesting `ParsedFruitDelivery` in the record.** A record cannot implement an interface nested inside itself: the compiler reports cyclic inheritance. So it is a file of its own.
- **Still wrong:** each rule is a hand-written `if` with a message; with seven commodities and two records each, fourteen copies, and the rules are hidden in code.

### 5. Bean Validation

The constraints become annotations on the record's components (`@NotBlank`, `@Min(1)`, `@Max(10_000)`), declared once and visible.

- **First version, rejected: validating each value by property name.** The property names are strings that repeat the component names. Add a component and forget its call, and its constraint is silently never checked.
- **Second version: validate the constructor's arguments.** Bean Validation checks the arguments of a constructor against its parameter constraints, without calling it. A record's canonical constructor has exactly the components as parameters, so one call covers all of them. The compiler must keep parameter names, or the violations name `arg0`.
- **Rejected: the framework's `@Valid` on the consumer method.** It is not wired for message consumers, and the framework maintainers say Bean Validation was not built for this.

### 6. Enforcing parse

Deprecation is removed. The constructor carries a comment, "for trusted data only", and an architecture test forbids inbound modules to call the constructor of any `Parsed…` domain value. A first version of the rule selected classes by name (`…Receiver`) and missed helper classes; the final one selects every class of an inbound module, by the module the class was compiled in.

**Still wrong:** everything so far assumes the message can be read.

### 7. Broken messages

Invalid JSON, `"quantity": "abc"`, and a tombstone (a message without a value) never reach `parse()`. They fail in the deserializer or the Receiver, the framework stops the channel, and after a restart the same message stops it again: a poison pill.

The change: these [Unprocessable messages](../../../GLOSSARY.md#messaging) go to a [Dead-letter topic](../../../GLOSSARY.md#messaging). The deserializer no longer fails the channel, the failure strategy dead-letters, and the dead-letter producer gets an explicit serializer. The Receiver rejects a tombstone itself. Details: [Kafka with Quarkus: The DLQ mechanics](../../technologies/kafka/quarkus.md#the-dlq-mechanics).

**Still wrong:** the strategy dead-letters *every* failure. A delivery that arrives while the database is down is dead-lettered too, although nothing is wrong with it.

### 8. Transient failures

An unprocessable message is marked with its own exception. A [Transient failure](../../../GLOSSARY.md#messaging) is retried a few times (3 × 1 s), never an unprocessable one. If it persists, the channel stops without committing, so the message is read again after a restart. A custom failure strategy sends the unprocessable to the Dead-letter topic and stops on anything else. A retry may log `RECEIVED` twice.

- **Rejected: a Dead-letter topic alone.** It turns an outage into a topic full of valid messages, replayed by hand.

## Part 2: HTTP Receivers

### 9. `@Valid` on the DTO

The obvious first attempt: constraints and `@Valid` on the request DTO; the framework answers `400` by itself. It is the right tool where there is no domain type. Here there is one, `FruitOrder`, with the same rules.

- **Rejected:** two copies of the rules drift. Raise a limit on one and forget the other, and either valid requests get a `400`, or the request passes `@Valid` and the domain constructor throws, a `500`.

### 10. The same parse on HTTP

The DTO becomes bare, and the Receiver calls `FruitOrder.parse()` and switches, exactly as on Kafka. Only the invalid branch differs: a client is waiting, so it answers `400` with the messages. One mechanism, and the rules once.

- **Rejected: deserializing the body into the domain type.** A violation then happens inside the deserializer, which the framework answers with a `500`; and the domain type is tied to JSON.
- **Still wrong:** `{}` gives a quantity of `0`, and the client gets "must be greater than or equal to 1" for a field it never sent. `"abc"` fails in the deserializer, and the client gets the framework's own error body.

### 11. JSON structure errors

The layer below the domain. Three layers, each only if the one before passed: strict deserialization for this resource, with its own messages; structure errors from the DTO (a missing field); then `parse()`. Details: [HTTP JSON API: Demo](../../technologies/http-jsonapi/validation.md#demo-json-numbers-three-layers-and-a-message-array).

- **Rejected here: string fields in the DTO.** A JSON number should be a JSON number; a string field makes clients send `"5"`. (The tta Scaffolder takes the other side of this choice for APIs whose clients are its own: [Scaffolder: an all-text DTO](../../technologies/http-jsonapi/validation.md#scaffolder-an-all-text-dto-and-field-message).)

### 12. HTML form text

A form field is always text, even a number input, and an empty field is an empty string. Converting it in the Receiver would put validation back into the adapter. The domain record gets the text overload, `parse(String, String)`, with the text constraints on a private constructor that is never called ([Text input](README.md#text-input)).

- **Rejected: `Invalid(List<String>)`.** It loses the path and the value of each violation.
- **Rejected: a third sealed case, `Unparseable`.** Every `switch` would have to handle it.

### 13. Multi-item purchase

A purchase is a list of items, each with a product and a quantity. Each item is parsed; the purchase is invalid if any item is, and reports the violations by item index. All or nothing. A bug where a negative quantity raised the stock disappeared with it.

### 14. Business rules

Three apples asked for, two in stock. That is not a validation error: it depends on state, and `parse()` stays pure. The Handler decides it, as a sealed outcome (`Completed` or `Rejected` with the shortages), checking and deducting in one transaction that locks the stock rows in a fixed order. HTTP answers `409`.

- **Rejected: missing stock as a violation.** It would make `parse()` depend on the database, and `400` ("fix the request") would mean the same as `409` ("retry or buy less").
- **Gained:** the rule is decided in core under a lock; a Kafka Receiver with the same rule (the cashpoint) reserves what is there and records the shortfall as a stock discrepancy.

## Part 3: A schema registry

### 15. Avro

One channel (bakery deliveries) carries Avro with a schema in a registry. The contract is explicit, and the wire record is generated. Nothing else changes: the Receiver still calls `parse()`, because a schema describes structure, not domain constraints. Details and the rejected alternatives (constraints in the schema, a shared schema module, an in-memory registry, Avro without a registry, the registry client's own specific-record reader): [Kafka with validation: With a schema](../../technologies/kafka/validation.md#with-a-schema-avro).

**Still wrong:** with the registry down, a valid delivery cannot be deserialized, and it is dead-lettered. Step 8's problem again, one layer lower.

### 16. Registry outage

A deserialization failure is now either the message's fault (an unknown schema id, bytes that do not decode) or the registry's (connection refused, a timeout, a `5xx`). A handler around the deserializer sees the real exception, retries a registry failure a few times, and then stops the channel; the message's own faults are dead-lettered as before. A unit test classifies each case.

- **Rejected: telling them apart in the failure strategy.** It gets a new exception that carries only the original's message, so it would match strings like "Connection refused".

### 17. Recap

| Failure | Detected by | Then |
|---|---|---|
| the values break a domain constraint | `parse()` | `<OP>_INVALID` logged, message skipped (Kafka); `400` (HTTP) |
| the input cannot be processed | the deserializer, or the Receiver's check for a tombstone | Dead-letter topic |
| the schema registry failed | the deserialization failure handler | retry, then stop |
| anything else (the database is down) | the Receiver's retry | retry 3 ×, then stop without committing |

Only the domain row uses the same mechanism on every boundary; the layers around it are each Technology's own. The full table by boundary is on the [concept page](README.md#where-it-sits-in-tta).

## Also rejected: a shared `Validated<T>`

Not a step of its own: one generic result type for all domain values. Either it is copied seven times, or it needs a marker interface and a cast, which loses the exhaustive `switch`.

## Sources

The supermarket demo @07dadee, [docs/tutorial/validation-history](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/docs/tutorial/validation-history), steps 1–17 and its README.
