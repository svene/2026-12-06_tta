# Step 10: The same `parse()`

## Where you are

The JSON endpoint validates its request record with `@Valid`, and the domain record `FruitOrder`
declares the same constraints again ([step 9](09-http-declarative-valid.md)).

## The problem

Two copies of every rule, which can drift apart.

## The change

Keep the constraints where they belong, on the domain record, and give `FruitOrder` exactly the
shape `FruitDelivery` got in Part 1: a sealed `ParsedFruitOrder`, a throwing constructor for
trusted data, and `parse()` for untrusted input.

```java
public sealed interface ParsedFruitOrder permits FruitOrder, ParsedFruitOrder.Invalid {
    record Invalid(Set<ConstraintViolation<FruitOrder>> violations) implements ParsedFruitOrder {}
}
```

```java
public record FruitOrder(@NotBlank String productName, @Min(1) @Max(2000) int quantity) implements ParsedFruitOrder {

    private static final Constructor<FruitOrder> CANONICAL_CONSTRUCTOR =
        declaredConstructor(FruitOrder.class, String.class, int.class);

    /** For trusted data only - throws on a violation. Untrusted input must go through parse(). */
    public FruitOrder {
        Set<ConstraintViolation<FruitOrder>> violations = validate(productName, quantity);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
    }

    public static ParsedFruitOrder parse(String productName, int quantity) {
        Set<ConstraintViolation<FruitOrder>> violations = validate(productName, quantity);
        return violations.isEmpty()
            ? new FruitOrder(productName, quantity)
            : new ParsedFruitOrder.Invalid(violations);
    }

    private static Set<ConstraintViolation<FruitOrder>> validate(String productName, int quantity) {
        return validateParameters(CANONICAL_CONSTRUCTOR, productName, quantity);
    }
}
```

The request record loses its annotations. It only describes the wire format:

```java
public record FruitOrderRequest(String productName, int quantity) {}
```

The resource method parses and `switch`es, just like the Kafka Receiver. **Only the `Invalid`
branch differs:** instead of logging and carrying on, it answers the caller with a `400`:

```java
@POST
@Path("/order-fruits")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public Response orderFruits(FruitOrderRequest request) {
    return switch (FruitOrder.parse(request.productName(), request.quantity())) {
        case ParsedFruitOrder.Invalid invalid -> badRequest(messagesOf(invalid.violations()));
        case FruitOrder order -> {
            fruitsHandler.order(order);
            yield Response.noContent().build();
        }
    };
}

private static List<String> messagesOf(Set<? extends ConstraintViolation<?>> violations) {
    return violations.stream().map(ConstraintViolation::getMessage).toList();
}

static Response badRequest(List<String> messages) {
    return Response.status(Response.Status.BAD_REQUEST).entity(messages).build();
}
```

The `400` body is a plain JSON array, for example `["must not be blank"]`. No `@Valid`, no
exception mapper: the method builds the response itself, and a reader sees both outcomes in one
place.

> This is the demo's body at the time. TTA has since decided that a JSON API answers every error
> as RFC 9457 problem details, with the violations in `errors` ([ADR 0003](../../../adr/0003-http-errors-are-problem-details.md)).
> The method still builds the response itself.

The guarantee now runs all the way through the core. `FruitsHandler.order(FruitOrder)` takes the
domain type, and so does the outbound port to the supplier:

```java
public interface FruitSupplierSPI {
    void placeOrder(FruitOrder fruitOrder);
}
```

Only the Service unpacks it, at the very last moment, into the supplier's own wire format:

```java
@ApplicationScoped
public class FruitSupplierService implements FruitSupplierSPI {

    @Inject
    @RestClient
    FruitSupplierClient client;

    @Override
    public void placeOrder(FruitOrder fruitOrder) {
        client.placeOrder(new OrderRequest(fruitOrder.productName(), fruitOrder.quantity()));
    }
}
```

The architecture test from [step 6](06-enforcing-parse.md) covers the new endpoint without any
change: `FruitOrder` implements a `Parsed*` interface, and `ProductApiReceiver` lives in an inbound
module.

> **Detour: deserializing the JSON straight into `FruitOrder`.** Why have a `FruitOrderRequest` at
> all? Jackson can call `FruitOrder`'s constructor directly from the body. But then an invalid
> value makes the constructor throw *during deserialization*, wrapped in a Jackson
> `ValueInstantiationException`. Quarkus has no built-in `400` mapping for that, so the client gets
> a `500`, unless you write an exception mapper, which puts validation back into exception
> handling. It also ties the domain record to the JSON format. See
> [Validation, "Rejected alternatives"](../README.md#rejected-alternatives).

## What you gained

- **One mechanism for both boundaries.** Kafka and HTTP use the same `parse()` and the same sealed
  result. What differs is one decision, in the Receiver:

  | Boundary | Someone waiting for an answer? | `Invalid` branch |
  |---|---|---|
  | Kafka consumer | No | Log, carry on with the next message |
  | HTTP endpoint | Yes, the client | Answer `400` with the messages |

- **The rules exist once.** Change `@Max(2000)` on `FruitOrder` and every boundary follows.
- **Valid by type, from the Receiver to the Service.** No layer in between has to check
  again.

Why `@Valid` is still the simpler choice when there is no domain type, and why it never worked for
Kafka anyway: [Validation, "Rejected alternatives"](../README.md#rejected-alternatives).

## What is still wrong

`parse()` only sees values. Some requests don't have them:

```json
{}
{"productName": "Apple"}
{"productName": "Apple", "quantity": "abc"}
```

The first two give `quantity = 0`, because a missing JSON field becomes the `int` default: the
client gets "must be greater than or equal to 1" for a field it never sent. The third fails in
Jackson before the method runs, and the client gets Quarkus's default error body, which looks
nothing like your `["..."]` array. The next step handles this layer.

---

← [Step 9](09-http-declarative-valid.md) · [Overview](README.md) · [Step 11](11-json-structure-errors.md) →
