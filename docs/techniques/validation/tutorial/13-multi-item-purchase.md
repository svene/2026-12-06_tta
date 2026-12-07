# Step 13: Multi-item purchase

## Where you are

Single orders are parsed the same way at every boundary: Kafka, JSON and HTML form, with a text
overload for form input ([step 12](12-html-form-text.md)).

## The problem

A customer buys several products at once. The same purchase arrives through three boundaries: the
JSON API (`POST /api/products/purchase`), the shop's HTML form, and cashpoint events on Kafka.

```json
{"items": [
    {"productName": "Apple",  "quantity": 3},
    {"productName": "Banana", "quantity": -2},
    {"productName": "",       "quantity": 1}
]}
```

Two items are invalid. What should happen to the valid one? If the Handler processes the items one
by one and stops at the first invalid one, the customer has paid for apples and the purchase is
half done. And what message tells the client *which* item was wrong?

There was also a real bug hiding here. Before purchases were validated, the stock deduction was:

```java
entity.availableAmount = Math.max(0, entity.availableAmount - delta);
```

With `delta = -2`, that is `available + 2`: buying a negative quantity of bananas *added* two
bananas to the stock.

## The change

The item gets the usual shape, with the text overload from step 12 for the shop form and the
JSON API:

```java
public record PurchaseItem(@NotBlank String productName, @Min(1) @Max(50) int quantity)
        implements ParsedPurchaseItem { ... }
```

On top of it, a small aggregate makes the whole purchase **all or nothing**. `Purchase.parse()`
takes the already parsed items and yields a `Purchase` only if every one of them is valid:

```java
/**
 * A purchase of several items, all-or-nothing: parse(List) only yields a Purchase if every item is
 * valid. Since every PurchaseItem is valid by construction, so is every Purchase - there are no
 * constraints of its own to check.
 */
public record Purchase(List<PurchaseItem> items) implements ParsedPurchase {

    public Purchase {
        items = List.copyOf(items);
    }

    public static ParsedPurchase parse(List<ParsedPurchaseItem> parsedItems) {
        SortedMap<Integer, Set<ConstraintViolation<PurchaseItem>>> violationsByItemIndex = new TreeMap<>();
        for (int i = 0; i < parsedItems.size(); i++) {
            if (parsedItems.get(i) instanceof ParsedPurchaseItem.Invalid invalid) {
                violationsByItemIndex.put(i, invalid.violations());
            }
        }
        if (!violationsByItemIndex.isEmpty()) {
            return new ParsedPurchase.Invalid(violationsByItemIndex);
        }
        return new Purchase(parsedItems.stream().map(PurchaseItem.class::cast).toList());
    }
}
```

`Invalid` keys the violations by the item's position, so the message can say which item failed:

```java
public sealed interface ParsedPurchase permits Purchase, ParsedPurchase.Invalid {

    record Invalid(SortedMap<Integer, Set<ConstraintViolation<PurchaseItem>>> violationsByItemIndex)
            implements ParsedPurchase {

        /** One message per violation, prefixed with its item, e.g. "items[1]: must not be blank". */
        public List<String> messages() {
            return violationsByItemIndex.entrySet().stream()
                .flatMap(e -> e.getValue().stream().map(v -> "items[" + e.getKey() + "]: " + v.getMessage()))
                .toList();
        }
    }
}
```

The JSON Receiver reads a Text wire type, as in [step 11](11-json-structure-errors.md): each
item's fields are text. The list itself can't be read as text, so it is the one structure left to
check before parsing: a missing body, a missing `items`, and `null` entries, all collected:

```java
public record PurchaseRequest(List<PurchaseRequestItem> items) {

    public static List<String> structureErrors(PurchaseRequest request) {
        if (request == null) return List.of("request body is required");
        if (request.items() == null) return List.of("items is required");
        var errors = new ArrayList<String>();
        for (int i = 0; i < request.items().size(); i++) {
            if (request.items().get(i) == null) errors.add("items[" + i + "]: must not be null");
        }
        return errors;
    }
}

public record PurchaseRequestItem(String productName, String quantity) {
}
```

A missing field inside an item is not on this list: it arrives as `null`, and the text overload
reports it as "must not be blank", like a blank one. The Receiver parses each item, then the list:

```java
public Response purchase(PurchaseRequest request) {
    var structureErrors = PurchaseRequest.structureErrors(request);
    if (!structureErrors.isEmpty()) return badRequest(structureErrors);
    var parsedItems = request.items().stream()
        .map(i -> PurchaseItem.parse(i.productName(), i.quantity()))
        .toList();
    return switch (Purchase.parse(parsedItems)) {
        case ParsedPurchase.Invalid invalid -> badRequest(invalid.messages());
        case Purchase purchase -> { ... }   // step 14
    };
}
```

For the example above, the client gets
`["items[1]: must be greater than or equal to 1", "items[2]: must not be blank"]`, and nothing is
deducted. A `"quantity": "abc"` in the first item would add `"items[0]: must be a number"` to the
same list.

The three boundaries differ only in their `Invalid` branch, as before:

- **JSON API:** `400` with `invalid.messages()`.
- **Kafka (cashpoint):** audit-log `INVALID` with the messages, keep consuming.
- **Shop form:** re-render the page with status `400` and the errors. A shop user can't map
  `items[1]` to a row, so the shop prefixes each message with the **product name** instead.

The shop has one more step *before* parsing. Its form has a quantity field for every product, and
most of them are empty or `0`. Those rows aren't invalid items; they are simply not in the cart.
That is cart logic, not validation, so the shop filters them out first:

```java
/** Cart semantics (UI concern, not validation): a row with a blank or 0 quantity is not in the cart. */
final class ShopCart {
    ...
    ParsedPurchase parse() {
        return Purchase.parse(items.stream().map(row -> PurchaseItem.parse(row.name(), row.quantity())).toList());
    }

    /** Prefixed with the product name rather than items[i]: a shop user can't map an index to a row. */
    List<String> errorsOf(ParsedPurchase.Invalid invalid) {
        return invalid.violationsByItemIndex().entrySet().stream()
            .flatMap(e -> e.getValue().stream().map(v -> items.get(e.getKey()).name() + ": " + v.getMessage()))
            .toList();
    }
}
```

An empty list is not an error: it parses to an empty `Purchase`, which changes nothing.

## What you gained

- **All or nothing.** The Handler only ever sees a fully valid basket. One bad item rejects the
  whole request.
- **The aggregate needs no rules of its own.** Its items are valid by construction, so it is too.
- **Every error at once, with its position,** formatted per boundary.
- **The negative-quantity bug is gone,** not by fixing the arithmetic, but because a `PurchaseItem`
  with a negative quantity can't exist.

## What is still wrong

A valid purchase can still be impossible: three apples requested, two in stock. Is that a
validation error? The next step argues that it isn't.

---

← [Step 12](12-html-form-text.md) · [Overview](README.md) · [Step 14](14-business-rules.md) →
