# From no validation to "parse, don't validate"

A tutorial in 17 steps that takes you from no validation to the [validation Technique](../README.md),
in a TTA application built with Quarkus: from Receivers that pass raw input straight into the core,
to one pattern used at every inbound boundary, Kafka and HTTP alike, and what a schema registry
changes about it. Each step fixes the problem the previous one left, and says why the alternatives
were dropped.

Each step is a small Markdown file that builds on the previous one and takes about five minutes to
read. The code is given as snippets, not as a runnable project. They are written to be copied and
adapted for a similar application, so the imports that matter are shown and unrelated code is left
out. The steps write by hand what an annotation processor generates today; [step 17](17-recap.md)
shows the short form. A check as the Scaffolder writes it without this Technique, an `if` and a
message per rule in the Receiver, is called
[Hand-written validation](../../../../GLOSSARY.md#validation).

## Who it is for

A Java developer who knows records and a little Quarkus, but not the supermarket demo the steps were
written against. Its names (fruit deliveries, fruit orders, purchases, bakery deliveries) are kept
as examples only. Sealed interfaces,
pattern-matching `switch` and Jakarta Bean Validation are introduced as they are needed.

## The running example

A supermarket keeps an inventory of products.

- **Kafka:** suppliers announce **fruit deliveries** on the topic `fruit-deliveries`. A delivery
  names a product and a quantity, and the inventory goes up by that quantity.
- **HTTP:** an administrator **orders fruit** from a supplier, via a JSON endpoint
  (`POST /api/products/order-fruits`) and via an HTML form.

The application has six more commodities (vegetables, dairy, …) and a multi-item purchase. They are
mentioned only where they add something new: Part 3 uses **bakery deliveries**, the one channel
that carries Avro instead of JSON.

Three [panels](../../../../GLOSSARY.md#the-architecture) of TTA matter here:

- **Inbound:** the [Receivers](../../../../GLOSSARY.md#roles), a Kafka consumer or a REST resource.
  They receive [untrusted input](../../../../GLOSSARY.md#validation).
- **The [core](../../../../GLOSSARY.md#the-architecture):** the [Handlers](../../../../GLOSSARY.md#roles) and the domain types.
- **Outbound:** the [Services](../../../../GLOSSARY.md#roles) behind the SPIs: the database, the supplier's REST API.

## The layers you will meet

Bad input is not one thing. By the end of the tutorial, each kind of problem is handled at its own
layer:

| Layer | Example | Handled in |
|---|---|---|
| Transport | invalid JSON, a tombstone, the database or the schema registry is down | Kafka failure strategy and deserialization failure handler, JAX-RS exception mappers |
| Structure | a missing field, `"quantity": "abc"` | the [Wire type](../../../../GLOSSARY.md#validation) (or, read as text, the text `parse()`), or the Avro schema |
| Domain constraints | a blank name, a quantity of `-5` | the domain record's `parse()` |
| Business rules | not enough stock | the use case in the core |

## Steps

**Part 1: Kafka Receivers**

1. [No validation](01-no-validation.md): the starting point
2. [A throwing constructor](02-throwing-constructor.md): no invalid `FruitDelivery` can exist
3. [`Optional` parse](03-optional-parse.md): a way in that doesn't throw
4. [A sealed parse result](04-sealed-parse-result.md): parse, don't validate
5. [Bean Validation](05-bean-validation.md): constraints as annotations, declared once
6. [Enforcing `parse()`](06-enforcing-parse.md): an architecture test instead of `@Deprecated`
7. [Broken messages](07-broken-messages.md): a dead-letter topic for what can't be read
8. [Transient failures](08-transient-failures.md): retry, then stop

**Part 2: HTTP Receivers**

9. [Declarative `@Valid`](09-http-declarative-valid.md): the obvious first attempt
10. [The same `parse()`](10-http-same-parse.md): one mechanism for both boundaries
11. [JSON structure errors](11-json-structure-errors.md): the layer below the domain; use a text wire type
12. [HTML form text](12-html-form-text.md): a quantity that arrives as text
13. [Multi-item purchase](13-multi-item-purchase.md): all or nothing
14. [Business rules](14-business-rules.md): where validation ends

**Part 3: A schema registry**

15. [A schema on the wire](15-avro-schema.md): Avro on one Kafka channel, and what it doesn't replace
16. [The registry is down](16-registry-outage.md): a deserialization failure that isn't the record's fault
17. [Recap](17-recap.md): the final picture

The finished Technique is on the [concept page](../README.md), and how to apply it to a new
feature, without the way there, is in [Validation for a new feature](../new-feature.md). This
tutorial walks the way there; the concept page explains the result. Steps link to it instead of repeating it.

## Sources

The supermarket demo @07dadee,
[docs/tutorial/validation-history](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/docs/tutorial/validation-history):
each step is the file of the same name there, with TTA vocabulary and links to this repo.
