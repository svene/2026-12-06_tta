# Step 14: Business rules

## Where you are

A purchase is parsed all-or-nothing into a `Purchase` whose items are all valid
([step 13](13-multi-item-purchase.md)).

## The problem

```json
{"items": [{"productName": "Apple", "quantity": 3}]}
```

This purchase is valid: a known product, a quantity between 1 and 50. But only two apples are in
stock. It is tempting to add a check to `parse()`, or a custom constraint like `@InStock`, and
report it as one more `ConstraintViolation`.

That would be a mistake, for three reasons:

- **It depends on state, not on input.** The same request is fine at 9:00 and impossible at 9:05.
  Validation answers "is this input well-formed and acceptable?"; the answer must not change while
  the input stays the same.
- **It must be decided where the state is, atomically.** Two customers buying the last apple at the
  same time both pass a check made before the deduction. Only the code that deducts the stock,
  inside the transaction, can decide it correctly.
- **The right reaction is different.** A `400 Bad Request` says "your request is wrong, don't send
  it again like this". Here the request is fine; the world isn't in the state it needs. HTTP has a
  status for that: `409 Conflict`.

And at the cashpoint, the reaction is different again: the customer has already walked out with
the apples. There is nothing to reject.

## The change

Stock is a **business rule**, decided in the core, *after* `parse()`, and reported with its own
sealed type, not as a `ConstraintViolation`:

```java
/** Result of PurchaseHandler.checkout. A business outcome, not validation: the purchase itself is valid. */
public sealed interface PurchaseOutcome {

    record Completed() implements PurchaseOutcome {}

    /** Not enough stock for at least one item; nothing was deducted. */
    record Rejected(List<Shortage> shortages) implements PurchaseOutcome {

        /** One message per shortage, e.g. "Apple: only 2 in stock (requested 3)". */
        public List<String> messages() {
            return shortages.stream().map(Shortage::message).toList();
        }
    }
}
```

The use case has two entry points, one per situation, which share the deduction and differ only in
the policy for a shortage:

```java
/** What deductAll does when a product has less stock than requested. */
public enum OnShortage {
    /** Deduct nothing at all (online checkout: don't sell what isn't there). */
    REJECT,
    /** Deduct everything, stock never below 0 (physical store: the goods are already gone). */
    CAP_AT_ZERO
}
```

```java
/** Online purchase: all-or-nothing, rejected if any item is not in stock. */
public PurchaseOutcome checkout(Purchase purchase) {
    var deduction = inventory.deductAll(quantitiesByName(purchase), OnShortage.REJECT);
    if (!deduction.shortages().isEmpty()) {
        return new PurchaseOutcome.Rejected(deduction.shortages());
    }
    return new PurchaseOutcome.Completed();
}

/** Physical-store sale: the goods are already gone, so it is recorded, never rejected. */
public void recordStoreSale(Purchase purchase) {
    var deduction = inventory.deductAll(quantitiesByName(purchase), OnShortage.CAP_AT_ZERO);
    deduction.shortages().forEach(shortage ->
        auditLog.log("PurchaseHandler: STOCK_DISCREPANCY", shortage.discrepancyMessage()));
}
```

Selling more than is on record at the cashpoint means the *inventory* was wrong, not the sale. So
the stock is capped at `0`, and the gap is logged as a discrepancy for someone to look into.

The Service makes the online case safe under concurrency. Inside one transaction, it locks
each product's row (`SELECT ... FOR UPDATE`) before reading the stock, in **product-name order**,
so that two baskets with the same products always lock them in the same order and can't deadlock.
On `REJECT` with a shortage, it rolls the transaction back:

```java
@Transactional
public StockDeduction deductAll(SortedMap<String, Integer> quantitiesByName, OnShortage onShortage) {
    var shortages = new ArrayList<Shortage>();
    quantitiesByName.forEach((name, quantity) -> {          // sorted by name: a fixed lock order
        var row = stockTable.findByNameForUpdate(name).orElse(null);
        int available = row == null ? 0 : row.availableAmount();
        if (available < quantity) shortages.add(new Shortage(name, quantity, available));
        if (row != null) stockTable.setAvailable(row.id(), Math.max(0, available - quantity));
    });
    if (onShortage == OnShortage.REJECT && !shortages.isEmpty()) {
        QuarkusTransaction.setRollbackOnly();               // all or nothing
    }
    return new StockDeduction(shortages);
}
```

(The snippet leaves out that the demo's real method also returns the updated products.)

The JSON Receiver now has two nested `switch`es, one per question:

```java
return switch (Purchase.parse(parsedItems)) {
    case ParsedPurchase.Invalid invalid -> badRequest(invalid.messages());          // 400: the input is wrong
    case Purchase purchase -> switch (purchaseHandler.checkout(purchase)) {
        case PurchaseOutcome.Rejected rejected -> conflict(rejected.messages());     // 409: the stock isn't there
        case PurchaseOutcome.Completed completed -> Response.noContent().build();
    };
};
```

What about upper limits like `@Max(50)` per item? They *are* validation: they depend only on the
input. The line is not "simple vs. complicated", it is "input only vs. input plus state".

## What you gained

- **Validation stays pure.** `parse()` depends on nothing but its arguments, so it can run anywhere,
  in any order, and is trivial to test.
- **The business rule is decided where it can be decided correctly:** in the core, at the moment
  of the deduction, under a lock.
- **The client can tell the difference.** `400` means "fix your request", `409` means "try again
  later or buy less". The cashpoint, which can't reject, records a discrepancy instead.

When a business rejection *should* go to a dead-letter topic on the Kafka side (usually: it
shouldn't), is discussed in
[Validation, "Business rules are not validation"](../README.md#business-rules-are-not-validation) and [Kafka with validation, "Unprocessable is not invalid"](../../../technologies/kafka/validation.md#unprocessable-is-not-invalid).

## What is still wrong

Nothing at the HTTP boundary. Back on the Kafka side, one thing is still informal: the contract with
the suppliers exists only as a Java record on your side. Part 3 tries a schema registry on one
channel.

---

← [Step 13](13-multi-item-purchase.md) · [Overview](README.md) · [Step 15](15-avro-schema.md) →
