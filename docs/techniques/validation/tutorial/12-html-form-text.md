# Step 12: HTML form text

## Where you are

The JSON endpoint reads its body into a Text wire type and passes the text to
`FruitOrder.parse(String, String)`, the text overload that doesn't exist yet
([step 11](11-json-structure-errors.md)). Only `parse(String, int)` does.

## The problem

The admin page orders fruit through an HTML form, handled by a second Receiver:

```html
<form hx-post="/admin/order-fruits" hx-target="next .order-error">
    <input name="productName">
    <input name="quantity" type="number">
    <button>Order</button>
</form>
<p class="order-error"></p>
```

Form fields arrive as text. The obvious Receiver signature doesn't work:

```java
public Response orderFruits(@FormParam("productName") String productName,
                            @FormParam("quantity") int quantity) { ... }
```

For `quantity=` (empty) or `quantity=abc`, JAX-RS fails to convert the parameter *before the
method runs*, and the browser gets Quarkus's default `400` page instead of a message below the
form. So the Receiver takes a `String`. But then who turns it into an `int`, and who reports "not
a number"?

If the Receiver does it with `Integer.parseInt` and a `try`/`catch`, validation is back in the
adapter, and "not a number" is a hand-made string while "must not be blank" for the product name
comes from `parse()`. The user would see them in two different ways, or not together.

What you want is one more overload, `parse(String productName, String quantity)`, that reports "must
be a number" through the **same** `ParsedFruitOrder.Invalid`. But `Invalid` holds
`ConstraintViolation`s, and a failed `parseInt` isn't one. You can't reasonably build a
`ConstraintViolation` by hand.

## The change

Let Bean Validation produce it. Add a second constructor to the record, with **text-level**
constraints on its parameters, and validate the input against it exactly as `validate()` validates
against the canonical constructor, again without invoking it:

```java
public record FruitOrder(@NotBlank String productName, @Min(1) @Max(2000) int quantity) implements ParsedFruitOrder {

    private static final Constructor<FruitOrder> CANONICAL_CONSTRUCTOR =
        declaredConstructor(FruitOrder.class, String.class, int.class);
    private static final Constructor<FruitOrder> TEXT_CONSTRUCTOR =
        declaredConstructor(FruitOrder.class, String.class, String.class);

    // ... canonical compact constructor, parse(String, int), validate() as before

    /**
     * Never invoked: it only exists so Bean Validation can check text input against its parameter
     * constraints (see parse(String, String)). Records require it to delegate to the canonical one.
     * A blank quantity passes @Pattern on purpose, so it's reported only as "must not be blank".
     */
    private FruitOrder(@NotBlank String productName,
                       @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String quantity) {
        this(productName, Integer.parseInt(quantity.trim()));
    }

    /**
     * For text input, e.g. an HTML form field: checks that quantity is a number (at most 9 digits,
     * so it always fits an int), then applies the same constraints as parse(String, int).
     */
    public static ParsedFruitOrder parse(String productName, String quantity) {
        Set<ConstraintViolation<FruitOrder>> violations = validateParameters(TEXT_CONSTRUCTOR, productName, quantity);
        return violations.isEmpty()
            ? parse(productName, Integer.parseInt(quantity.trim()))
            : new ParsedFruitOrder.Invalid(violations);
    }
}
```

Some details:

- **At most 9 digits.** Any 9-digit number fits an `int`, so `parseInt` after a passing check can't
  throw. A 10-digit quantity is "must be a number", which is close enough: `@Max(2000)` would
  reject it anyway.
- **Sign allowed.** `-5` is a number; the canonical constructor's `@Min(1)` reports it with the same
  message as on the JSON API.
- **Blank passes `@Pattern`.** Otherwise an empty field would get two messages, "must not be blank"
  and "must be a number".
- **This is why constructors are looked up by parameter types.** With two constructors,
  `getDeclaredConstructors()[0]` may return either one (see [step 5](05-bean-validation.md)).

The Receiver is the same `switch` as everywhere, with an HTML `Invalid` branch:

```java
@POST
@Path("/order-fruits")
@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
public Response orderFruits(@FormParam("productName") String productName,
                            @FormParam("quantity") String quantity) {
    return switch (FruitOrder.parse(productName, quantity)) {
        case ParsedFruitOrder.Invalid invalid -> badRequest(invalid.violations());
        case FruitOrder fruitOrder -> {
            fruitsHandler.order(fruitOrder);
            yield orderAccepted();
        }
    };
}

@Inject
Template orderErrors;   // Qute: an HTML fragment with one line per message

private Response badRequest(Set<? extends ConstraintViolation<?>> violations) {
    return Response.status(Response.Status.BAD_REQUEST)
        .entity(orderErrors.data("messages", violations.stream().map(ConstraintViolation::getMessage).toList()))
        .type(MediaType.TEXT_HTML)
        .build();
}

private static Response orderAccepted() {
    // 200 with an empty body (not 204, which htmx never swaps) clears a previous error below the form
    return Response.ok("", MediaType.TEXT_HTML).build();
}
```

On the page, htmx (version 4 swaps `4xx` responses by default) puts the fragment into the
`<p class="order-error">` right below the form that caused it, and a successful order's empty body
clears it again.

Why not the alternatives? Changing `Invalid` to `List<String>` gives up the property path and the
invalid value. A third sealed case such as `Unparseable` would have to be handled by every `switch`,
including the Kafka and JSON Receivers that can never produce it. See
[Validation, "Text input"](../README.md#text-input).

The JSON Receiver from [step 11](11-json-structure-errors.md#recommended-a-text-wire-type) calls
the same overload: a JSON body read as text needs exactly this check, and now it compiles.

## What you gained

- **Text input fits the same mechanism.** "must be a number" is an ordinary `ConstraintViolation`
  in the same `Invalid`, so a blank name and a non-numeric quantity are reported together.
- **The Receivers have no conversion code.** The form and the JSON Receiver pass their text to
  `parse()` unchanged.
- **The rules are still declared once.** The text constructor only adds what is specific to text;
  the range comes from the canonical constructor.

## What is still wrong

So far every input is one order: one product, one quantity. A purchase has a list of items, and
"is this request valid?" now has to be answered for all of them together.

---

← [Step 11](11-json-structure-errors.md) · [Overview](README.md) · [Step 13](13-multi-item-purchase.md) →
