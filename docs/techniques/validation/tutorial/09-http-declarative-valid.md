# Step 9: Declarative `@Valid`

## Where you are

Part 1 is done: the Kafka Receivers parse every message into a sealed result, the core takes only
valid domain records, and broken messages and outages each have their own reaction
([step 8](08-transient-failures.md)).

Part 2 starts with an HTTP endpoint in the same state the Kafka Receiver was in at
[step 1](01-no-validation.md). An administrator orders fruit from a supplier:

```http
POST /api/products/order-fruits
Content-Type: application/json

{"productName": "Apple", "quantity": 200}
```

```java
public record FruitOrderRequest(String productName, int quantity) {}
```

```java
@Path("/api/products")
public class ProductApiReceiver {

    @Inject
    FruitsHandler fruitsHandler;

    @POST
    @Path("/order-fruits")
    @Consumes(MediaType.APPLICATION_JSON)
    public void orderFruits(FruitOrderRequest request) {
        fruitsHandler.order(request.productName(), request.quantity());
    }
}
```

## The problem

`{"productName": "", "quantity": -5}` goes straight to the supplier.

## The change

Unlike a Kafka consumer, a REST endpoint is the case Bean Validation in Quarkus was built for. Put
the constraints on the request record and `@Valid` on the parameter:

```java
public record FruitOrderRequest(@NotBlank String productName, @Min(1) @Max(2000) int quantity) {}
```

```java
@POST
@Path("/order-fruits")
@Consumes(MediaType.APPLICATION_JSON)
public void orderFruits(@Valid FruitOrderRequest request) {
    fruitsHandler.order(request.productName(), request.quantity());
}
```

With `quarkus-hibernate-validator` on the classpath, Quarkus validates the body before the method
runs and answers an invalid one with `400 Bad Request` and a violation report. No other code is
needed.

## What you gained

- **Invalid orders are rejected,** with a useful `400`, for one annotation per rule.
- **The caller gets the answer.** This is the important difference from Kafka: an HTTP client is
  waiting, so rejecting the request is exactly right.

For an endpoint whose data never becomes a domain type, this is a perfectly good solution, and
often the best one.

## What is still wrong

This endpoint's data *does* become a domain type. Part 1 taught the core to take `FruitDelivery`
instead of `(String, int)`, and the same reasoning applies to orders: `FruitsHandler.order` should
take a `FruitOrder` that can't be invalid. So write it, the same way as `FruitDelivery`:

```java
public record FruitOrder(@NotBlank String productName, @Min(1) @Max(2000) int quantity)
        implements ParsedFruitOrder { ... }
```

Now look at the two records side by side:

```java
public record FruitOrderRequest(@NotBlank String productName, @Min(1) @Max(2000) int quantity) {}
public record FruitOrder       (@NotBlank String productName, @Min(1) @Max(2000) int quantity) implements ParsedFruitOrder { ... }
```

The same rules, declared twice. Raise the limit to 5000 on one and forget the other, and either
valid orders get a `400`, or the request passes `@Valid` and then `new FruitOrder(...)` throws,
which the client sees as a `500`. The next step drops `@Valid` and reuses the mechanism from Part 1.

---

← [Step 8](08-transient-failures.md) · [Overview](README.md) · [Step 10](10-http-same-parse.md) →
