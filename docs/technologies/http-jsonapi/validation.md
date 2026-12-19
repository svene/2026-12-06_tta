# HTTP JSON API with validation

How the [validation Technique](../../techniques/validation/) applies at a [JSON API](README.md) Receiver. The Technique is the same everywhere: untrusted input becomes a domain value only through `parse()`, and the caller switches over the sealed result. The only thing that differs at each boundary is what the invalid branch does.

## The invalid branch: answer 400

| Boundary | Synchronous caller? | The invalid branch |
|---|---|---|
| HTTP | yes, the client | answers `400` with the violations, as [Problem details](README.md#errors-are-problem-details) |
| Kafka | no, nobody to reject a message to | records the message with its violations, then skips it ([Kafka with validation](../kafka/validation.md)) |

The client is waiting, so rejecting the request is exactly right. The status is `400`, not `422`, on every HTTP boundary.

The Receiver builds the `400` itself, in the method, from the `switch`. There is no `@Valid` and no exception mapper for validation, so a reader sees both outcomes in one place. (A Scaffolder project without the validation Technique has [Hand-written validation](../../../GLOSSARY.md#validation): a `validate()` in the Receiver checks the request, and the Receiver converts the text with `Integer.parseInt`; the same `400` problem details, but the rules are not the domain's. Adding the Technique replaces both with `parse()`.)

```java
public Response accept(ReservationJson request) {
    LOG.infof("RESERVATION_RECEIVED %s", request);
    if (request == null) return ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", List.of(new FieldViolation(List.of(), "must not be empty")));
    return switch (Reservation.parse(request.name(), request.persons())) {
        case Reservation reservation -> Response.status(Response.Status.CREATED)
                .entity(new AcceptedJson(reservationHandler.accept(reservation))).build();
        case ParsedReservation.Invalid invalid -> ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", FieldViolation.of(invalid.violations()));
    };
}
```

- **The [Wire type](../../../GLOSSARY.md#validation) stays bare.** The request record has no constraint annotations and no `@Valid`. The rules live on the domain record, once, so the JSON API, an HTML form and a Kafka consumer all enforce the same ones. Declaring them on the wire type too gives two copies that drift: raise a limit on one and forget the other, and either valid requests get a `400`, or the request passes `@Valid` and then the domain constructor throws, which the client sees as a `500`.
- **Deserialize into the wire type, never into the domain type.** If Jackson calls the domain record's constructor, a violation happens during deserialization, wrapped in a `ValueInstantiationException`. Quarkus has no built-in `400` mapping for it, so the client gets a `500`, unless an exception mapper puts validation back into exception handling. It also ties the domain record to the JSON format.
- **Log** `<OP>_RECEIVED` before any check and `<OP>_INVALID` (WARN) in the invalid branch. The Handler logs `<OP>_PROCESSING`.

## Below the domain: missing and mistyped input

`parse()` only sees values. Some requests don't have them:

| Body | Without care |
|---|---|
| *(empty)* | the request record is `null` → `NullPointerException`, `500` |
| `{}` | an `int` field defaults to `0`, and the client gets "must be greater than or equal to 1" for a field it never sent |
| `{"quantity": "abc"}`, `{"quantity": {}}` | Jackson fails before the method runs, and the client gets the framework's own error body |
| `{"quantity": "5"}`, `{"quantity": 5.7}` | Jackson silently converts `"5"` and truncates `5.7` to `5` |
| `{"quantity": 1` | an empty `400` |

These are [Structure errors](../../../GLOSSARY.md#validation). The contract stays typed either way; what differs is the wire type the Receiver reads into. **Use a Text wire type**; the Technique gives the reasons in ["Typed or text wire type"](../../techniques/validation/README.md#typed-or-text-wire-type). The Scaffolder realises the Text wire type, the supermarket demo the Typed one.

### What Jackson does with each field type

Verified with Jackson 2.21.8 and 3.1.3, which behave the same for these field types:

| JSON value | `String` field | `Integer` field |
|---|---|---|
| `5`, `"5"` | `"5"` | `5` |
| `5.7` | `"5.7"` | `5` (truncated) |
| `true` | `"true"` | fails |
| `""` | `""` | `null` |
| `"abc"` | `"abc"` | fails |
| a number beyond `int` | the text | fails |
| `{}`, `[]` | fails | fails |
| missing, `null` | `null` | `null` |

Jackson 3 differs only for primitives: for an `int` field, `""` or a missing field fails instead of becoming `0`. A `String` field takes every scalar as text, so with a Text wire type only an object, an array or invalid JSON fail in Jackson.

### Text wire type (the Scaffolder's) and problem details

Every value field of the request record is text (`ReservationJson(String name, String persons)`), and the Receiver calls the domain's text overload `parse(String, String)`.

- A missing field arrives as `null`, and the text constructor's `@NotBlank` reports it. `{}` gives a `400` naming every field.
- `"abc"`, `5.7` and `true` reach `parse()` and become "must be a number" with a field name, together with the other fields' violations.
- A `null` body is answered before `parse()`, with the pointer `#` for the whole body: `"errors": [{"detail": "must not be empty", "pointer": "#"}]`.
- The `400` body is [Problem details](README.md#errors-are-problem-details) of the type `<base>/invalid-input`, one entry in `errors` per violation, with its [Message code](../../../GLOSSARY.md#messages) and parameters, sorted by pointer, then detail:

  ```json
  {
    "type": "https://example.org/problems/invalid-input",
    "title": "Invalid input",
    "status": 400,
    "errors": [{ "detail": "must be greater than 0", "pointer": "#/persons",
                 "code": "jakarta.validation.constraints.Positive.message", "params": {} }]
  }
  ```

  The codes are for a client that shows messages in its user's language: it may translate them itself, and `detail` stays English ([Message codes](../../techniques/validation/README.md#message-codes)). Not generated by the Scaffolder yet ([svene/2026-11-29_tta-scaffolder#76](https://github.com/svene/2026-11-29_tta-scaffolder/issues/76)); the shared `ProblemResponse` gives them to both HTTP modules.

  The pointer is made from the violation's path ([`FieldViolation`](../../techniques/validation/quarkus.md#the-shared-plumbing)): Hibernate Validator reports a constructor parameter as `Reservation.persons`, so the pointer is `#/persons`; an item of a list is `#/items/1/quantity`. This works when the wire type's field names match the record's components. When they differ, rename the fields of the mapped result in that Receiver.
- **The mapping is shared, never copied into a Receiver.** `FieldViolation.of(violations)` (path, message, sorted) comes from the [Shared library](../../../GLOSSARY.md#structure) `tta-validation`, and every boundary uses it. On top of it, `tta-http` has `ProblemDetail` (the body's record), `ProblemType` (the interface of the types) and `ProblemResponse.invalidInput(LOG, "<OP>_INVALID", violations)`, which logs the event at WARN on the Receiver's own logger and builds the `400`. The Receiver passes its logger and its event name, so the log keeps the Receiver's category and `<OP>_INVALID` stays visible in the Receiver. Until Scaffolder 1.11.0 each project had these classes itself, `FieldViolation` in `core` and the others in a Library module `lib-http` (before [ADR 0005](../../adr/0005-form-errors-are-problem-details.md): `cross.jsonapi` of `inbound-http-jsonapi`). Before [ADR 0003](../../adr/0003-http-errors-are-problem-details.md) they were `ViolationJson` and `BadRequest`, and the body was `[{"field", "message"}]`.
- Valid input answers `201`.

The API contract (and any spec written for it) still says `persons` is a number. A client that follows it sends `2` and cannot tell that the Receiver reads text.

### Typed wire type (the demo's), three layers, and a message array

The demo reads JSON numbers as numbers and checks the request in three layers. Each runs only if the one before passed, so a client never gets a domain message for a field it didn't send.

1. **Deserialization**, strict, for this resource only. `@CustomDeserialization(StrictJsonReader.class)` on the resource reads the body with a copy of the global `ObjectMapper` whose coercion config fails on `"5"`, `""`, `5.7` and `true` for an integer, and on `123`, `5.7` and `true` for a string. The global mapper stays lenient, because the Kafka deserializers use it and have their own answer to unreadable input (the dead-letter topic). Its failures reach the unreadable-body mappers below, with messages for the expected type: `["quantity: must be an integer"]`, `["productName: must be a string"]`, `["items: must be a list"]`, `["items[0].quantity: number is out of range"]`.

2. **Structure.** The request record uses `Integer`, not `int`, so a missing or `null` field stays `null`. A static `structureErrors(request)` lists every structure error, not just the first. It is static because an empty body arrives as `request == null`. The messages are shared in `RequestStructureErrorMessages`: `["request body is required"]` on every endpoint, `"productName is required"`, `"quantity is required"` (`{}` gets both). A blank `productName` is not a structure error: the field is there, and the domain's `@NotBlank` reports it.

   For a list, `PurchaseRequest.structureErrors` also rejects a missing list (`"items is required"`), `null` entries (`"items[1]: must not be null"`) and missing fields per item (`"items[0].productName is required"`), collected over all items. The per-item checks live in `PurchaseRequestItem.structureErrors(item, path)`; the request passes each item's path (`items[i]`) and concatenates the results. An explicit empty list is not an error. How a list is parsed is in the [validation Technique](../../techniques/validation/).

3. **Domain constraints**: `parse(String, int)`, then the `switch`.

```java
public Response orderFruits(FruitOrderRequest request) {
    var structureErrors = FruitOrderRequest.structureErrors(request);
    if (!structureErrors.isEmpty()) return badRequest(structureErrors);
    return switch (FruitOrder.parse(request.productName(), request.quantity())) {
        case ParsedFruitOrder.Invalid invalid -> badRequest(messagesOf(invalid.violations()));
        case FruitOrder order -> {
            fruitsHandler.order(order);
            yield Response.noContent().build();
        }
    };
}
```

The `400` body is a plain JSON array of messages, e.g. `["must not be blank"]` (`JsonResponses.badRequest`). It is less structured than a violation report, but it keeps the mapping from `Invalid` to the response explicit and local to the method. The demo predates [ADR 0003](../../adr/0003-http-errors-are-problem-details.md); a new API answers problem details instead, with the structure and deserialization messages as `errors` entries (`items[0].quantity` becomes the pointer `#/items/0/quantity`). Valid input answers `204`.

### Both: a body that cannot be read

Invalid JSON, and an object or an array where a single value belongs, fail in Jackson with either wire type; with a Typed wire type, a value of the wrong JSON type joins them. They happen before the method runs, so an exception mapper is the only place to catch them. Without one, the client gets Quarkus's `{"objectName":…,"line":…}` body, or an empty `400` for invalid JSON: not problem details.

Every Receiver that reads a JSON body declares two `@ServerExceptionMapper` methods, with or without the validation Technique: an unreadable body is a transport failure, not a validation. Declared *inside* the resource class, they apply to that class only; outside it, or in a base class, Quarkus applies them to every resource, including the HTML and view-model modules, so don't move them there. They delegate to a shared `JsonInputErrors`, which builds the message from the exception's JSON path:

```java
// Deserialization errors: the body never reached this class's methods. Not validation.
@ServerExceptionMapper
public Response mapMismatchedInput(MismatchedInputException e) {
    return ProblemResponse.invalidInput(LOG, "JSON_UNREADABLE", JsonInputErrors.of(e));
}

@ServerExceptionMapper
public Response mapWebApplicationException(WebApplicationException e) {
    return JsonInputErrors.of(e)
            .map(violations -> ProblemResponse.invalidInput(LOG, "JSON_UNREADABLE", violations))
            .orElseGet(() -> ProblemResponse.aboutBlank(e.getResponse().getStatusInfo()));
}
```

- The answer goes through the same `ProblemResponse.invalidInput` as the invalid branch, so it is the same problem type, with `errors` entries `{"detail": "must be valid JSON", "pointer": "#"}`, `{"detail": "must be a single value", "pointer": "#/persons"}`, and `{"detail": "must be a single value", "pointer": "#"}` for a top-level array. `JsonInputErrors` returns `FieldViolation`s, their path taken from the exception's JSON path; the whole body has the empty path. With the Text wire type, the message speaks of the contract, not of the Java type: an object in `persons` is not "must be a string" to a client promised a number.
- The event is `JSON_UNREADABLE`, at WARN. There is no `<OP>_RECEIVED` before it, because the method never ran.
- The second mapper unwraps the `WebApplicationException` Quarkus throws for JSON it can't tokenize. Any other `WebApplicationException` the Receiver class throws, such as a `NotFoundException`, is answered by `ProblemResponse.aboutBlank(status)`, the code the global mappers use too, so it is problem details; returning `e.getResponse()` would give an empty body. Unlike the global mappers it does not check `Accept`: every error the JSON API answers is problem details. It must not return `null`, which Quarkus answers with `204`. Over HTTP this fallback is rarely reached: a `404` for an unknown path or a `415` is decided before the Receiver class matches and goes to the global mappers, so a unit test calls the mapper directly with, e.g., `new NotFoundException()`.
- An empty body and a JSON `null` don't fail in Jackson: they reach the method as `null` and get `must not be empty` there.
- An architecture test requires both mappers in every class of the module that has a method with a request body (`json_api_receivers_map_unreadable_bodies`, in every project's [architecture test](../../architecture/quarkus-maven.md#architecture-tests)).

These mappers handle *deserialization*, which is not validation. Validation still has no exception mapper; the `switch` handles it.

### Choosing

| | Text wire type (Scaffolder) | Typed wire type (demo) |
|---|---|---|
| the contract | typed | typed |
| a wrong scalar type | a domain violation with a field name, with the other violations | a deserialization message with the JSON path, before anything else |
| `"5"` | accepted | rejected by the strict reader |
| `400` body | problem details, `errors: [{detail, pointer}]` | the demo's `["message", …]`, predating [ADR 0003](../../adr/0003-http-errors-are-problem-details.md); problem details for a new API |
| extra code | the two mappers, the text overload | the two mappers, `StrictJsonReader`, type messages in `JsonInputErrors`, `structureErrors` per request record |

Use the Text wire type; the Technique's [comparison](../../techniques/validation/README.md#typed-or-text-wire-type) gives the reasons.

## Applying it to a new feature

1. Give the domain record its `parse()` (and the text overload where input is text), as the [validation Technique](../../techniques/validation/) describes.
2. Keep the wire type bare: no annotations, no `@Valid`. With a Text wire type, every value field is a `String`.
3. In the Receiver method: log `<OP>_RECEIVED`, answer a `null` body, `switch` exhaustively over `parse()`, call the Handler in the valid case, answer `400` through `ProblemResponse.invalidInput` in the invalid case, and a Business rule's `409` through `ProblemResponse.of` with its `ProblemType`. A new Business rule adds its constant, status `409`, to the module's enum of problems (the Scaffolder's `JsonApiProblem`), and to the view models' enum if an Action answers it too.
4. In a new Receiver class, declare the two unreadable-body mappers (and, with a Typed wire type, `@CustomDeserialization(StrictJsonReader.class)`).

## Testing

A `@QuarkusTest` in the assembly module (the scaffolder's `ReservationReceiverTest`, the demo's `ProductApiReceiverTest`):

- valid input gives `201` (or `204`), and the Handler saw the value;
- one test per constraint: the `400` is `application/problem+json` of the type `…/invalid-input`, and its `errors` entry has the pointer and the detail;
- `{}` gives a `400` with an entry for every field;
- an invalid request never reaches the Handler;
- invalid JSON and an object where a value belongs give a `400` problem of the same type;
- with a Text wire type, `"abc"` for a number gives "must be a number" with its pointer;
- in the demo's style, each structure and deserialization error with its exact message (`missing_quantity_returns_400`, `purchase_reports_every_item_without_quantity`, `malformed_input_returns_400_with_json_messages`).

## Sources

- the supermarket demo @07dadee:
  - [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md), "Reference example: HTTP boundary", "Verified behavior", "Why the `400` body is a plain array", "Why not just deserialize the JSON body directly into `FruitOrder`?";
  - [validation-history](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/docs/tutorial/validation-history) steps 9–11.
- the validation skill @544d9fe, [references/boundaries/http-jsonapi.md](https://github.com/svene/2026-11-17_ai-skills/blob/544d9fe/plugins/tta/skills/validation/references/boundaries/http-jsonapi.md).
- the tta Scaffolder's [validation templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/validation) @60e0702 (`ReservationReceiver`, `ViolationJson`, `FieldViolation`) and the triptych template `cross/jsonapi/BadRequest`.
- [ADR 0003](../../adr/0003-http-errors-are-problem-details.md) and [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457.html) for the problem details body, which replaces `ViolationJson` and `BadRequest` from the templates above.
