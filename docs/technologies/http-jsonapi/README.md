# HTTP with a JSON API

A [Technology](../../../GLOSSARY.md#the-architecture): HTTP requests and responses with JSON bodies, for scripts, tests, other systems and separate frontends. It brings the [Technology module](../../../GLOSSARY.md#structure) `inbound-http-jsonapi`. Calling another system's JSON API is a different Technology, an outbound HTTP client (`outbound-httpclient` in the demo).

## What it is

A JSON API Receiver answers a caller who waits for the answer. That one fact decides most of its rules: a bad request is rejected to the caller, not logged and skipped as on [Kafka](../kafka/).

The JSON API pays off even when no outside client needs it. Driving a Handler through HTTP in a test is faster than through a browser, so flow tests can use the JSON API only. See [architecture: Testing](../../architecture/README.md#testing).

## Where it sits in TTA

```mermaid
flowchart LR
    C[client] -- JSON --> R["*Receiver<br/>inbound-http-jsonapi"]
    R --> H["*Handler<br/>core"]
```

- **Receiver** (`inbound-http-jsonapi`): a JAX-RS resource with thin methods. It maps the request body (the module's own [Wire type](../../../GLOSSARY.md#validation), a record) to domain values, calls one Handler and maps the result to a response. It never calls an SPI ([architecture: Who may call whom](../../architecture/README.md#who-may-call-whom)).
- **Wire types belong to the module.** The request and response records are the wire format and stay in `inbound-http-jsonapi`. No JSON type appears in `core`.
- **One Handler, many Receivers.** The same Handler usually serves an HTML Receiver too ([architecture: One Handler, many Receivers](../../architecture/README.md#one-handler-many-receivers)).

## Rules

- A Receiver method maps, calls one Handler, and builds its response itself. The response status is part of the method, not of an exception mapper.
- Invalid input is a `400` with the violations. With the [validation Technique](../../techniques/validation/), see [HTTP JSON API with validation](validation.md).

## Testing

A `@QuarkusTest` per Receiver in the assembly module, driving it over HTTP (RestAssured with Quarkus). It covers the valid request and every way the request can be rejected, with the exact body.

## Sources

- the supermarket demo @07dadee: [concepts.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/concepts.md), "HTML interface vs. JSON API".
- the [tta Scaffolder's triptych templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/triptych) @60e0702, `inbound-http-jsonapi`.
