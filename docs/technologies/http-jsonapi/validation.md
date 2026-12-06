# HTTP JSON API with validation

How the [validation Technique](../../techniques/validation/) applies at a [JSON API](README.md) Receiver. The Technique is the same everywhere: untrusted input becomes a domain value only through `parse()`, and the caller switches over the sealed result. The only thing that differs at each boundary is what the invalid branch does.

## The invalid branch: answer 400

| Boundary | Synchronous caller? | The invalid branch |
|---|---|---|
| HTTP | yes, the client | answers `400` with the violations |
| Kafka | no, nobody to reject a message to | records the message with its violations, then skips it ([Kafka with validation](../kafka/validation.md)) |

The client is waiting, so rejecting the request is exactly right. The status is `400`, not `422`, on every HTTP boundary.

The Receiver builds the `400` itself, in the method, from the `switch`. There is no `@Valid` and no exception mapper for validation, so a reader sees both outcomes in one place:

```java
public Response accept(ReservationJson request) {
    LOG.infof("RESERVATION_RECEIVED %s", request);
    if (request == null) return BadRequest.of(LOG, "RESERVATION_INVALID", List.of(new ViolationJson("body", "must not be empty")));
    return switch (Reservation.parse(request.name(), request.persons())) {
        case Reservation reservation -> Response.status(Response.Status.CREATED)
                .entity(new AcceptedJson(reservationHandler.accept(reservation))).build();
        case ParsedReservation.Invalid invalid -> BadRequest.of(LOG, "RESERVATION_INVALID", ViolationJson.of(invalid.violations()));
    };
}
```

- **The DTO stays the wire format.** It is a bare record with no constraint annotations and no `@Valid`. The rules live on the domain record, once, so the JSON API, an HTML form and a Kafka consumer all enforce the same ones. Declaring them on the DTO too gives two copies that drift: raise a limit on one and forget the other, and either valid requests get a `400`, or the request passes `@Valid` and then the domain constructor throws, which the client sees as a `500`.
- **Deserialize into the DTO, never into the domain type.** If Jackson calls the domain record's constructor, a violation happens during deserialization, wrapped in a `ValueInstantiationException`. Quarkus has no built-in `400` mapping for it, so the client gets a `500`, unless an exception mapper puts validation back into exception handling. It also ties the domain record to the JSON format.
- **Log** `<OP>_RECEIVED` before any check and `<OP>_INVALID` (WARN) in the invalid branch. The Handler logs `<OP>_PROCESSING`.

## Below the domain: missing and mistyped input

`parse()` only sees values. Some requests don't have them:

| Body | Without care |
|---|---|
| *(empty)* | the DTO is `null` → `NullPointerException`, `500` |
| `{}` | an `int` field defaults to `0`, and the client gets "must be greater than or equal to 1" for a field it never sent |
| `{"quantity": "abc"}` | Jackson fails before the method runs, and the client gets the framework's own error body |
| `{"quantity": "5"}`, `{"quantity": 5.7}` | Jackson silently converts `"5"` and truncates `5.7` to `5` |
| `{"quantity": 1` | an empty `400` |

These are *structure* errors, and they are the DTO's business, not the domain record's. Two realisations handle them.

### Scaffolder: an all-text DTO and `[{field, message}]`

Every field of the DTO is text (`ReservationJson(String name, String persons)`), and the Receiver calls the domain's text overload `parse(String, String)`.

- A missing field arrives as `null`, and the text constructor's `@NotBlank` reports it. `{}` gives a `400` naming every field.
- `"abc"` reaches `parse()` and becomes "must be a number" with a field name, not a Jackson error without one.
- A `null` body is answered before `parse()`: `[{"field": "body", "message": "must not be empty"}]`.
- The `400` body is `[{"field": "<component>", "message": "<message>"}]`, sorted by field, then message. The field is the last node of the violation's property path: Hibernate Validator reports a constructor parameter as `Reservation.persons`, so the field is `persons`. This works when the DTO's field names match the record's components. When they differ, rename the fields of the mapped result in that Receiver.
- **The mapping is shared, never copied into a Receiver.** `core` has `cross.validation.FieldViolation.of(violations)` (field, message, sorted), which every boundary uses. On top of it, `inbound-http-jsonapi` has `cross.jsonapi.ViolationJson.of` (the body's record) and `cross.jsonapi.BadRequest.of(LOG, "<OP>_INVALID", violations)`, which logs the event at WARN on the Receiver's own logger and builds the `400`. The Receiver passes its logger and its event name, so the log keeps the Receiver's category and `<OP>_INVALID` stays visible in the Receiver.
- Valid input answers `201`.

The cost: the API contract says a number is a string. If the API must accept JSON numbers only, keep the number type and accept Jackson's `400` for the wrong type.

### Demo: JSON numbers, three layers, and a message array

The demo keeps JSON numbers as numbers ("a JSON number should be a JSON number": a string field would make clients send `"5"`) and checks the request in three layers. Each runs only if the one before passed, so a client never gets a domain message for a field it didn't send.

1. **Deserialization**, strict, for this resource only. `@CustomDeserialization(StrictJsonReader.class)` on the resource reads the body with a copy of the global `ObjectMapper` whose coercion config fails on `"5"`, `""`, `5.7` and `true` for an integer, and on `123`, `5.7` and `true` for a string. The global mapper stays lenient, because the Kafka deserializers use it and have their own answer to unreadable input (the dead-letter topic).

   Jackson's errors happen before the method runs, so an exception mapper is the only place to catch them. Two `@ServerExceptionMapper` methods, declared inside the resource class so that they apply to it alone, delegate to the shared `JsonInputErrors`. It builds the message from the JSON path and the expected type: `["quantity: must be an integer"]`, `["productName: must be a string"]`, `["items: must be a list"]`, `["items[0].quantity: number is out of range"]`, `["request body is not valid JSON"]`, and otherwise `["<path>: has an invalid value"]`. They replace Quarkus's built-in `{"objectName":…,"line":…}` body and the empty `400` for invalid JSON. These mappers handle deserialization, which is not validation.

2. **Structure.** The DTO uses `Integer`, not `int`, so a missing or `null` field stays `null`. A static `structureErrors(request)` lists every structure error, not just the first. It is static because an empty body arrives as `request == null`. The messages are shared in `RequestStructureErrorMessages`: `["request body is required"]` on every endpoint, `"productName is required"`, `"quantity is required"` (`{}` gets both). A blank `productName` is not a structure error: the field is there, and the domain's `@NotBlank` reports it.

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

The `400` body is a plain JSON array of messages, e.g. `["must not be blank"]` (`JsonResponses.badRequest`). It is less structured than a violation report, but enough, and it keeps the mapping from `Invalid` to the response explicit and local to the method. Valid input answers `204`.

### Choosing

| | Scaffolder | Demo |
|---|---|---|
| numbers on the wire | strings | numbers |
| a wrong type | a domain violation with a field name | a deserialization message with the JSON path |
| `400` body | `[{field, message}]` | `["message", …]` |
| extra code | none beyond the shared mappers | `StrictJsonReader`, `JsonInputErrors`, two mappers, `structureErrors` per DTO |

Take the all-text DTO when the clients are your own (tests, a frontend) and field names in the body matter. Take the three layers when the API is a public contract with typed JSON.

## Applying it to a new feature

1. Give the domain record its `parse()` (and the text overload where input is text), as the [validation Technique](../../techniques/validation/) describes.
2. Keep the DTO bare: no annotations, no `@Valid`.
3. In the Receiver method: log `<OP>_RECEIVED`, answer a `null` body, `switch` exhaustively over `parse()`, call the Handler in the valid case, answer `400` through the module's shared mapper in the invalid case.

## Testing

A `@QuarkusTest` in the assembly module (the scaffolder's `ReservationReceiverTest`, the demo's `ProductApiReceiverTest`):

- valid input gives `201` (or `204`), and the Handler saw the value;
- one test per constraint: the `400` names the field and the message;
- `{}` gives a `400` naming every field;
- an invalid request never reaches the Handler;
- in the demo's style, each structure and deserialization error with its exact message (`missing_quantity_returns_400`, `purchase_reports_every_item_without_quantity`, `malformed_input_returns_400_with_json_messages`).

## Sources

- the supermarket demo @07dadee:
  - [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md), "Reference example: HTTP boundary", "Verified behavior", "Why the `400` body is a plain array", "Why not just deserialize the JSON body directly into `FruitOrder`?";
  - [validation-history](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/docs/tutorial/validation-history) steps 9–11.
- the validation skill @544d9fe, [references/boundaries/http-jsonapi.md](https://github.com/svene/2026-11-17_ai-skills/blob/544d9fe/plugins/tta/skills/validation/references/boundaries/http-jsonapi.md).
- the tta Scaffolder's [validation templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/validation) @60e0702 (`ReservationReceiver`, `ViolationJson`, `FieldViolation`) and the triptych template `cross/jsonapi/BadRequest`.
