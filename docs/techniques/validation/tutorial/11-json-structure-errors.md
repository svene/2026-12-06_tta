# Step 11: JSON structure errors

## Where you are

The JSON endpoint parses its bare request record into `FruitOrder` and answers `Invalid` with a
`400` whose body is a JSON array of messages ([step 10](10-http-same-parse.md)).

## The problem

Below the domain constraints there is a layer that `parse()` can't see, because it only gets
values. What different inputs produced:

| Body | What happened | What the client should get |
|---|---|---|
| *(empty)* | `request == null` → `NullPointerException`, `500` | `["request body is required"]` |
| `{}` | `quantity` defaults to `0` → "must be greater than or equal to 1" | `["productName is required", "quantity is required"]` |
| `{"productName": "Apple", "quantity": "abc"}` | Jackson fails → Quarkus's own error body | `["quantity: must be an integer"]` |
| `{"productName": "Apple", "quantity": "5"}` | Jackson silently converts it → `204` | `["quantity: must be an integer"]` |
| `{"productName": "Apple", "quantity": 5.7}` | Jackson silently truncates it to `5` → `204` | `["quantity: must be an integer"]` |
| `{"productName": "Apple", "quantity": 1` | empty `400` | `["request body is not valid JSON"]` |

These are *structure* errors: the request doesn't have the shape the API promises. They come
before the domain question "is this a valid order?", and they are the request record's business,
not the domain record's.

## The change

**1. Let the request record tell "missing" from "zero".** `quantity` becomes an `Integer`, so a
missing or `null` field stays `null`. A static method lists every structure error, not just the
first (static, because an empty body arrives as `request == null`):

```java
public record FruitOrderRequest(String productName, Integer quantity) {

    public static List<String> structureErrors(FruitOrderRequest request) {
        if (request == null) return List.of("request body is required");
        var errors = new ArrayList<String>();
        if (request.productName() == null) errors.add("productName is required");
        if (request.quantity() == null) errors.add("quantity is required");
        return errors;
    }
}
```

A blank `productName` is *not* a structure error: the field is there, and the domain's
`@NotBlank` reports it.

**2. Check the structure first, then the domain.**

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

**3. Make Jackson strict, for this resource only.** By default Jackson accepts `"5"` and `5.7` for
an `int`, and `123` for a `String`. Quarkus lets a resource use its own `ObjectReader`; this one is
a copy of the global mapper with those coercions switched off:

```java
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;

public class StrictJsonReader implements BiFunction<ObjectMapper, Type, ObjectReader> {

    @Override
    public ObjectReader apply(ObjectMapper globalMapper, Type type) {
        var strict = globalMapper.copy();
        strict.coercionConfigFor(LogicalType.Integer)
            .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
            .setCoercion(CoercionInputShape.EmptyString, CoercionAction.Fail)
            .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
            .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        strict.coercionConfigFor(LogicalType.Textual)
            .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
            .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
            .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        return strict.reader();
    }
}
```

```java
@Path("/api/products")
@CustomDeserialization(StrictJsonReader.class)
public class ProductApiReceiver { ... }
```

Why not change the global `ObjectMapper`? Your Kafka deserializers use it too, and they have their
own answer to unreadable input (the DLQ from [step 7](07-broken-messages.md)).

**4. Turn Jackson's errors into the same JSON array.** These errors happen before the method runs,
so an exception mapper is the only place to catch them. Declared *inside* the resource class,
`@ServerExceptionMapper` methods apply to this resource only:

```java
// Deserialization errors: the body never reached this class's methods. Not validation.
@ServerExceptionMapper
public Response mapMismatchedInput(MismatchedInputException e) {
    return badRequest(List.of(JsonInputErrors.messageFor(e)));
}

@ServerExceptionMapper
public Response mapWebApplicationException(WebApplicationException e) {
    return JsonInputErrors.messageFor(e).map(message -> badRequest(List.of(message))).orElseGet(e::getResponse);
}
```

`JsonInputErrors` builds the message from the exception: the JSON path (`quantity`,
`items[0].quantity`) and what was expected there:

```java
public static String messageFor(MismatchedInputException e) {
    return describe(pathOf(e)) + ": " + expectation(e.getTargetType());
}

private static String expectation(Class<?> targetType) {
    if (targetType == null) return "has an invalid value";
    if (targetType == Integer.class || targetType == int.class) return "must be an integer";
    if (targetType == String.class) return "must be a string";
    if (Collection.class.isAssignableFrom(targetType)) return "must be a list";
    return "has an invalid value";
}
```

Its second overload unwraps the `WebApplicationException` Quarkus throws for JSON that can't even
be tokenized, and reports `"request body is not valid JSON"` (or `"<path>: number is out of range"`
for a number too big for an `int`).

Note the line this draws: the mappers handle *deserialization*, which is not validation. Validation
still has no exception mapper; the `switch` handles it.

> **Detour: `String` fields in the request record.** Reading `quantity` as a `String` would avoid
> every Jackson error, and the domain could report "must be a number" itself. It was rejected for
> the JSON API: it would make the API contract say `quantity` is a string, and clients would start
> sending `"5"`. A JSON number should be a JSON number. (For HTML forms, where everything *is*
> text, the next step does exactly this.)

## What you gained

Every bad body now gets a precise message in the same format, and the layers are clearly apart:

1. **Deserialization** (Jackson, strict): not JSON, or a value of the wrong JSON type → mapper.
2. **Structure** (`structureErrors`): a body or field that is missing.
3. **Domain constraints** (`parse()`): a field that is there but not acceptable.

Each layer runs only if the one before passed, so a client never gets a domain message for a field
it didn't send.

## What is still wrong

The admin page has HTML forms for the same orders. A form field is always text, even
`<input type="number">`, and an empty field is an empty string. `FruitOrder.parse(String, int)`
can't take it, and converting the text in the Receiver would put validation back into the adapter.

---

← [Step 10](10-http-same-parse.md) · [Overview](README.md) · [Step 12](12-html-form-text.md) →
