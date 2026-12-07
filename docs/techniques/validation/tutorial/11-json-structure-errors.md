# Step 11: JSON structure errors

## Where you are

The JSON endpoint parses its bare request record into `FruitOrder` and answers `Invalid` with a
`400` whose body is a JSON array of messages ([step 10](10-http-same-parse.md)).

## The problem

Below the domain constraints there is a layer that `parse()` can't see, because it only gets
values. The request record is `FruitOrderRequest(String productName, int quantity)`. What different
inputs produced:

| Body | What happened | What is wrong |
|---|---|---|
| *(empty)* | `request == null` → `NullPointerException`, `500` | a client error answered as a server error |
| `{}` | `quantity` defaults to `0` → "must be greater than or equal to 1" | a domain message for a field the client didn't send |
| `{"productName": "Apple", "quantity": "abc"}` | Jackson fails → Quarkus's own error body | not the API's body format, and nothing else is reported |
| `{"productName": "Apple", "quantity": {}}` | Jackson fails → Quarkus's own error body | the same |
| `{"productName": "Apple", "quantity": 5.7}` | Jackson silently truncates it to `5` → `204` | the client ordered something it didn't ask for |
| `{"productName": "Apple", "quantity": 1` | empty `400` | no message at all |

These are *structure* errors: the request doesn't have the shape the API promises. The contract
says `quantity` is a number, and a client that follows it sends `5`. The errors come from clients
that don't: a bug, an old version, someone typing a request with curl.

There are two ways to handle them. **Both keep the contract typed**: the API still promises a
number. They differ only in the type the Receiver reads the body into, its
[Wire type](../../../../GLOSSARY.md#validation), which the client never sees.

## The change

**Use a Text wire type.** It needs one layer instead of three and less code, and it reports every
error with its field name. The Typed wire type follows as the alternative, because you will meet
it: the supermarket demo uses it. [Choosing](#choosing) gives the reasons.

### Recommended: a Text wire type

Read every value field as text, and let the domain parse the text:

```java
public record FruitOrderRequest(String productName, String quantity) {
}
```

```java
public Response orderFruits(FruitOrderRequest request) {
    if (request == null) return badRequest(List.of("request body is required"));
    return switch (FruitOrder.parse(request.productName(), request.quantity())) {
        case ParsedFruitOrder.Invalid invalid -> badRequest(messagesOf(invalid.violations()));
        case FruitOrder order -> {
            fruitsHandler.order(order);
            yield Response.noContent().build();
        }
    };
}
```

`FruitOrder.parse(String, String)` is the **text overload**: it checks that `quantity` is a number,
converts it and delegates to `parse(String, int)`. It doesn't exist yet; [step 12](12-html-form-text.md)
builds it, together with the HTML forms, where every field is text anyway.

A `String` field takes whatever JSON value arrives as text: `5`, `"5"`, `5.7` and `true` all reach
`parse()`, which accepts `5` and `"5"` and reports the others as "must be a number". A missing field
arrives as `null` and is "must not be blank". So:

- `{}` gets "must not be blank" for both fields;
- `"abc"`, `5.7` and `true` get "must be a number";
- a blank name and a non-numeric quantity are reported together, with the domain violations.

There is no layer between deserialization and `parse()`: the text overload is the structure check.

### Alternative: a Typed wire type

Read `quantity` as a number, and check the structure before the domain.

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
an `Integer` (truncating `5.7` to `5`), and `123` for a `String`. Quarkus lets a resource use its
own `ObjectReader`; this one is a copy of the global mapper with those coercions switched off:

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

### Both: a body that cannot be read

Some bodies fail in Jackson with either wire type: invalid JSON, and an object or an array where a
single value belongs. With a Typed wire type, a value of the wrong JSON type joins them. These
errors happen before the method runs, so an exception mapper is the only place to catch them.
Declared *inside* the resource class, `@ServerExceptionMapper` methods apply to this resource
only:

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

Every Receiver that reads a JSON body declares these two methods. The logic is shared in
`JsonInputErrors`, which builds the message from the exception: the JSON path (`quantity`,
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
for a number too big for an `int`). Any other `WebApplicationException` keeps its own response.

With a Text wire type the messages should speak of the contract, not of the Java type: an object in
`quantity` is not "must be a string" for a client that was promised a number. There, the only
`MismatchedInputException` left is a value that isn't a single value, so the message is
`"quantity: must be a single value"`.

Note the line this draws: the mappers handle *deserialization*, which is not validation. Validation
still has no exception mapper; the `switch` handles it.

### Choosing

| | Typed wire type | Text wire type |
|---|---|---|
| a client that follows the contract | accepted | accepted |
| `{}` | "productName is required", "quantity is required" | "must not be blank" for both |
| `"abc"`, `true`, `5.7` | "quantity: must be an integer", before anything else is checked | "must be a number", together with the domain violations |
| `"5"` | rejected by the strict reader | accepted |
| layers in the Receiver | deserialization, structure, domain | domain only |
| extra code | `StrictJsonReader`, `structureErrors` per request record, the type messages in `JsonInputErrors` | the text overload, which forms need anyway |

The client can't tell which one you chose, as long as it follows the contract. A client that
doesn't is better served by the Text wire type: whatever it sends becomes a message with a field
name. The Typed wire type wins only when an API spec is generated from the code, because its Java
types equal the contract's; with a Text wire type, each field states its contract type once. That
doesn't outweigh the rest: **use the Text wire type**.

The following steps use it. One structure check is left even then: a list, which
[step 13](13-multi-item-purchase.md) adds.

## What you gained

Every bad body now gets a precise message in the same format, and each layer runs only if the one
before passed, so a client never gets a domain message for a field it didn't send:

1. **Deserialization** (Jackson): not JSON, or not the shape of the wire type → mapper.
2. **Structure**: a body or field that is missing, or a value of the wrong type. A Typed wire type
   checks it in `structureErrors` and the strict reader; a Text wire type leaves it to the text
   overload of `parse()`.
3. **Domain constraints** (`parse()`): a field that is there but not acceptable.

## What is still wrong

The JSON Receiver calls `FruitOrder.parse(String, String)`, and so far only
`parse(String, int)` exists. The admin page needs the text overload too: it has HTML forms for the
same orders. A form field is always text, even `<input type="number">`, and an empty field is an
empty string. Converting the text in the Receiver would put validation back into the adapter.

---

← [Step 10](10-http-same-parse.md) · [Overview](README.md) · [Step 12](12-html-form-text.md) →
