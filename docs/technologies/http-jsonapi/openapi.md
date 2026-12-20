# HTTP JSON API with OpenAPI

How the [OpenAPI Technique](../../techniques/openapi/README.md) applies to [HTTP with a JSON API](README.md). The general rules, the generator and the Contract test are on the Technique's pages; this page adds what is particular to the JSON API.

## What it is

The JSON API's spec is `inbound-http-jsonapi/src/main/openapi/inbound-http-jsonapi.yaml`. It describes every path the module's Receivers serve, with their request bodies, their success responses and their errors as [Problem details](../../../GLOSSARY.md#http-errors). Each feature is one tag, so one Contract: tag `Purchase` gives `PurchaseContract`, implemented by `PurchaseReceiver`.

## Where it sits in TTA

As on the [Technology page](README.md#where-it-sits-in-tta): the Receiver maps, calls one Handler, and builds its response. It now implements its feature's Contract, generated into the Receiver's own feature slice ([ADR 0008](../../adr/0008-contracts-in-their-feature-slice.md)); the problem types it names are in `cross.problem` ([Errors are problem details](README.md#errors-are-problem-details)).

## Rules

### Errors in the spec

- **Problem details are one schema, `ProblemDetail`**, and one reusable response, `components.responses.Problem`, with the content type `application/problem+json`. Its `errors` items are the schema `ProblemDetailError`, the nested record `ProblemDetail.Error`. The record carries `errors`, like every other member beyond RFC 9457's five, in its `@JsonAnyGetter` map `extensions`; the structural test accepts that map in place of the properties that are not components, because the schema allows `additionalProperties`.

  ```yaml
  components:
    responses:
      Problem:
        description: problem details (RFC 9457)
        content:
          application/problem+json:
            schema: {$ref: '#/components/schemas/ProblemDetail'}
    schemas:
      ProblemDetail:
        type: object
        required: [type, title, status]
        properties:
          type: {type: string, format: uri}
          title: {type: string}
          status: {type: integer}
          detail: {type: string}
          instance: {type: string, format: uri}
          errors:
            type: array
            items: {$ref: '#/components/schemas/ProblemDetailError'}
        additionalProperties: true
      ProblemDetailError:
        type: object
        required: [detail, pointer]
        properties:
          detail: {type: string}
          pointer: {type: string}
          code: {type: string}
          params: {type: object, additionalProperties: true}
  ```

  `ProblemDetail` comes from the [Shared library](../../../GLOSSARY.md#structure) `tta-http`. Since Scaffolder 1.13.0 its errors carry a [Message code](../../../GLOSSARY.md#messages), `code` and `params`; they are not `required`, because a message without a key has none.

- **Each operation documents the errors a caller handles for it**: `400` when it reads a body or parameters, `409` once per Business rule it can reject, `404` when its path names a resource that may not exist. The `400` refers to `InvalidInput` (below), the others to `Problem`.
- **A Business rule's `409` has a schema of its own** that extends `ProblemDetail` with the rule's members, so a caller sees `shortages` and its item type:

  ```yaml
  InsufficientStockProblem:
    allOf:
      - $ref: '#/components/schemas/ProblemDetail'
      - type: object
        required: [shortages]
        properties:
          shortages: {type: array, items: {$ref: '#/components/schemas/Shortage'}}
  ```

  The record stays the one `ProblemDetail`, whose extension map carries `shortages`. The structural test checks an `allOf` over `ProblemDetail` as `ProblemDetail` and needs no record for it; `Shortage` has its record like any schema.
- **Invalid input has a schema of its own too**, for the same reason: in `ProblemDetail`, `errors` is optional, so a `400` without it would pass the traffic check. `InvalidInputProblem` makes it required, and the reusable response `components.responses.InvalidInput` carries it:

  ```yaml
  responses:
    InvalidInput:
      description: invalid input; one error per violation
      content:
        application/problem+json:
          schema: {$ref: '#/components/schemas/InvalidInputProblem'}
  schemas:
    InvalidInputProblem:
      allOf:
        - $ref: '#/components/schemas/ProblemDetail'
        - type: object
          required: [errors]
  ```
- **The errors every operation can give are not repeated per operation**: `405`, `406`, `415` and `500` come from the global mappers, for every path alike. The spec's `info.description` says so once, and that their body is `ProblemDetail` with `type: about:blank`. Their tests are [Invalid-input tests](../../../GLOSSARY.md#boundary), so the coverage layer does not count them as undocumented.
- **`ProblemDetail` is not shared with the view models' spec.** They answer it too, for their `404`, `405` and `5xx`, but their only caller never shows it ([OpenAPI: Trade-offs](../../techniques/openapi/README.md#trade-offs)).

### Wire types

- Request records are [Text wire types](../../../GLOSSARY.md#validation) unless a field says `format: typed`; response records are typed ([OpenAPI: Wire types](../../techniques/openapi/README.md#wire-types)). The spec still says `type: integer`, so a caller who follows it cannot tell.
- The unreadable-body mappers stay on each Receiver that reads a JSON body ([with validation](validation.md#both-a-body-that-cannot-be-read)): a body that is not JSON never reaches the Contract's method.

## Applying it to a new feature

The Technique's [steps](../../techniques/openapi/README.md#applying-it-to-a-new-feature), with:

- in step 1, each error the operation answers, referring to `Problem`, and a `<Rule>Problem` schema for each new Business rule;
- in step 2, the new records in the feature slice of `inbound-http-jsonapi`, and a `schemaMappings` entry for each schema an operation names directly;
- in step 5, the tests of the [Technology](README.md#testing), which the Contract test now also validates against the spec.

## Testing

- **Layer 3** sends each request schema's `example` without one required property and expects `400` with an `errors` entry whose `pointer` is `#/<property>`.
- **Layer 4** validates the `application/problem+json` bodies too: a `400` without `errors`, or a `409` without its rule's members, fails.
- **Tests of the global mappers** (an unknown path, a wrong method, a `500`) are Invalid-input tests.

## Trade-offs

- **The global errors are documented once, in prose, not per operation.** Repeating `405`, `406`, `415` and `500` on every operation would make the coverage layer demand a test of each per operation, for behaviour that one mapper gives everywhere. The price: a generated client does not know their shape from the spec, only from its description.
- **One `ProblemDetail` record with an extension map, against one record per Business rule.** The record keeps a Receiver's `409` to one builder call ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)); the spec still states each rule's members for the caller, and the traffic layer checks them.

## Sources

See the [Technique](../../techniques/openapi/README.md#sources).
