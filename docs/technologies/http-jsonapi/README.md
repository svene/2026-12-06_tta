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
- Every error is [Problem details](../../../GLOSSARY.md#http-errors) ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)), described below.
- Every Receiver that reads a JSON body declares the two unreadable-body mappers, with or without the validation Technique ([HTTP JSON API with validation: a body that cannot be read](validation.md#both-a-body-that-cannot-be-read)).

### Errors are problem details

Every `4xx` and `5xx` the API answers has the content type `application/problem+json` and an [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457.html) body:

| Error | Status | `type` | `title` | Other members |
|---|---|---|---|---|
| invalid input (violations, unreadable body) | `400` | `<base>/invalid-input` | `Invalid input` | `errors` |
| a [Business rule](../../../GLOSSARY.md#validation) rejects the request | `409` | one per rule, e.g. `<base>/insufficient-stock` | e.g. `Insufficient stock` | the rule's data, e.g. `shortages` |
| any other error: no such resource, method not allowed, not acceptable, unsupported media type, server error | `404`, `405`, `406`, `415`, …, `500` | `about:blank` | the HTTP reason phrase | none |

```json
{
  "type": "https://example.org/problems/invalid-input",
  "title": "Invalid input",
  "status": 400,
  "errors": [
    { "detail": "must be greater than 0", "pointer": "#/items/1/quantity",
      "code": "jakarta.validation.constraints.Positive.message", "params": {} },
    { "detail": "must not be blank", "pointer": "#/persons",
      "code": "jakarta.validation.constraints.NotBlank.message", "params": {} }
  ]
}
```

- **`errors`** holds one entry per violation: `detail` is its message, `pointer` a JSON Pointer in URI-fragment form to the offending value in the request body (`#/persons`, `#/items/1/quantity`; `#` for the whole body). Entries are sorted by pointer, then detail, so the body is stable for tests. With the [validation Technique](../../techniques/validation/README.md#message-codes) each entry also has a [Message code](../../../GLOSSARY.md#messages) and its parameters, so that a client can show the message in its user's language (generated since Scaffolder 1.13.0). `detail` stays English.
- **Problem types are a small closed set.** `about:blank` for every error whose status says it all; one of the application's own absolute URIs for invalid input and for each Business rule, so a client switches on `type`, never on text. A Business rule's type is also its Message code. A URI is a configured base plus a name (`https://example.org/problems/invalid-input`); no page needs to exist at it, but it never changes once published. The `409`'s data goes into extension members named after the rule.
- **`detail` only where the type does not explain the problem.** Invalid input has none: its `title` and `errors` say it all. `instance` is not used.
- **The Receiver builds its `400` and `409` itself**, through one shared builder that logs the operation at WARN and takes the status from the type. Only errors no Receiver method sees are answered by exception mappers: an unreadable body ([HTTP JSON API with validation](validation.md#both-a-body-that-cannot-be-read)) and, through the global mappers, every other `4xx` and `5xx`.
- **The global mappers answer problem details only to a JSON caller**, one whose `Accept` header names `application/json` or `application/problem+json`. A wildcard (`*/*`, `application/*`) does not count: browsers send `*/*` next to `text/html`, and curl sends it alone, so both get the server's default error response. A JSON caller sends `application/json`; one that accepts only `application/problem+json` gets a `406` (as problem details) from every endpoint that answers `application/json`. The global mappers apply to every resource of the application, so a module that serves HTML keeps its own error pages. The [view models](../http-json-vm/) are such a JSON caller: their `404`, `405` and `5xx` are problem details too.
- Status codes stay as they are: `400` for invalid input, never `422`; `409` for a Business rule.

### Quarkus

The types come from the [Shared library](../../../GLOSSARY.md#structure) `tta-http` ([svene/2026-12-18_tta-libs](https://github.com/svene/2026-12-18_tta-libs), [ADR 0011](../../adr/0011-domain-values-generated-from-a-shared-library.md)), because they are the same in every project. Both inbound HTTP modules and the assembly module, for its global mappers, depend on it ([ADR 0005](../../adr/0005-form-errors-are-problem-details.md)). Until Scaffolder 1.11.0 they were a Library module of each project, `lib-http` ([ADR 0007](../../adr/0007-library-modules.md)). The library does not use a problem-details library: the Quarkiverse `quarkus-resteasy-problem` extension builds problems from thrown exceptions, which clashes with the Receiver building its response itself (see the ADR). Spring's `ProblemDetail` is the equivalent there, with the same members.

```java
// tta-http: the body
public record ProblemDetail(URI type, String title, int status, String detail, URI instance,
                            @JsonAnyGetter Map<String, Object> extensions) {
    // code and params are left out of the JSON if the message has no key
    public record Error(String detail, String pointer, String code, Map<String, Object> params) {}
}

// tta-http: a type of our own; the base URI is configured (problem.base-uri)
public interface ProblemType {
    ProblemType INVALID_INPUT = …;       // 400, invalid-input, the same in every project
    int status();
    URI uri(String base);
    String title();
}

// the project, cross.problem of inbound-http-jsonapi: the closed set of its Business-rule problems
public enum JsonApiProblem implements ProblemType {
    INSUFFICIENT_STOCK(409, "insufficient-stock", "Insufficient stock");
    // status, slug and title; uri(base) is ProblemType.uri(base, slug)
}
```

```java
// in a Receiver method
case ParsedReservation.Invalid invalid ->
    ProblemResponse.invalidInput(LOG, "RESERVATION_INVALID", FieldViolation.of(invalid.violations()));  // 400
case Rejected(var shortages) ->
    ProblemResponse.of(LOG, "PURCHASE_REJECTED", JsonApiProblem.INSUFFICIENT_STOCK,
                       Map.of("shortages", shortages));                                   // 409
```

- **Each HTTP module has its own enum** of the Business rules it answers: `JsonApiProblem` in `inbound-http-jsonapi`, `ActionProblem` in `inbound-http-json-vm`. A new Business rule adds its constant there, status `409`, and in the other module's enum if that module answers it too.
- `ProblemResponse` builds the `jakarta.ws.rs.core.Response` with `application/problem+json`, logs `<OP>_…` at WARN on the Receiver's logger, and turns each `FieldViolation` into a `ProblemDetail.Error`, its pointer made from the violation's path. A null `detail`, `instance` or empty extension map is left out of the JSON.
- The global mappers live once per application, in the assembly module: one for every `WebApplicationException` (`404`, `405`, `406`, `415`, … with its own status) and one for any other `Throwable` as `500`. They check the request's `Accept` header before answering; a caller that is not a JSON caller gets `e.getResponse()` unchanged; the body comes from `ProblemResponse.aboutBlank(status)`, which the unreadable-body mappers use too. The `500` logs the exception; its body never contains it. A `405` never reaches a resource-local mapper: JAX-RS decides it before it matches the class.
- A project without the validation Technique has `FieldViolation` too, because `tta-http` brings `tta-validation`: its [Hand-written validation](../../../GLOSSARY.md#validation) builds the violations itself. The validation Technique gets them from `FieldViolation.of(violations)` ([Validation with Quarkus](../../techniques/validation/quarkus.md#the-shared-plumbing)).

## Testing

A `@QuarkusTest` per Receiver in the assembly module, driving it over HTTP (RestAssured with Quarkus). It covers the valid request and every way the request can be rejected, with the exact body and the content type `application/problem+json`. One test per global mapper checks an unknown path (`404`), a wrong method (`405`), a `500` that hides its exception, and that an HTML request and a `*/*` request are left alone.

Two rules of every project's [architecture test](../../architecture/quarkus-maven.md#architecture-tests) check that a JSON API answers errors only through `ProblemResponse` and that every Receiver reading a JSON body declares the unreadable-body mappers.

## Trade-offs

- **Problem details cost a bigger body and more mappers** than a bare list of messages, but every error has one shape, a client tells errors apart by `type`, and the format is a standard with an OpenAPI shape. See [ADR 0003](../../adr/0003-http-errors-are-problem-details.md), and for the shape in a spec, [with OpenAPI](openapi.md#errors-in-the-spec).

## Sources

- the supermarket demo @07dadee: [concepts.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/concepts.md), "HTML interface vs. JSON API".
- the [tta Scaffolder's triptych templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/triptych) @60e0702, `inbound-http-jsonapi`.
- [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457.html), Problem Details for HTTP APIs.
- Spring Framework reference, [Error Responses](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-ann-rest-exceptions.html) (`ProblemDetail`).
