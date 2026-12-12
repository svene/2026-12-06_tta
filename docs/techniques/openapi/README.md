# OpenAPI: spec-first Contracts

A [Technique](../../../GLOSSARY.md#the-architecture), optional: the [API](../../../GLOSSARY.md#boundary) of an inbound HTTP [Technology module](../../../GLOSSARY.md#structure) is written down first, as an OpenAPI document (the spec), and the code is held to it. Realised with Quarkus and Maven on [OpenAPI with Quarkus](quarkus.md). Its rules per Technology: [HTTP with a JSON API](../../technologies/http-jsonapi/openapi.md), [HTTP with JSON view models](../../technologies/http-json-vm/openapi.md). The decision and its alternatives: [ADR 0004](../../adr/0004-spec-first-openapi.md).

## What it is

The spec does three jobs:

- **Documentation.** A caller reads the paths, verbs, payloads, status codes and error bodies in one place, rendered by any OpenAPI viewer.
- **Client generation.** A caller generates its client from the spec, in any language. The system's own browser code is one such client ([HTTP with JSON view models](../../technologies/http-json-vm/openapi.md)).
- **A committed contract.** The spec is a file in the repository. A change to it is a change to the API, reviewed as such, and the build rejects a change that breaks existing callers.

**Spec-first** means the spec is written by hand and the code follows it, not the other way round. The spec is plain YAML, edited in an IDE with OpenAPI support (IntelliJ IDEA's bundled OpenAPI plugin: completion, validation, a preview). There is no designer tool and no second language in front of it.

The code follows the spec in two ways:

- **Generated: the [Contracts](../../../GLOSSARY.md#boundary).** A generator turns the spec's operations into one interface per feature: the paths, verbs, media types and parameters. A Receiver implements its feature's Contract, so a missing operation or a wrong path parameter does not compile.
- **Hand-written: the [Wire types](../../../GLOSSARY.md#validation).** Request and response bodies stay records written by hand, one per schema, with the schema's name. The generator refers to them instead of generating its own. A generated model would bring the generator's choices (builders, mutable fields, its annotations, its handling of nulls) into the module, and it could not be a [Text wire type](../../../GLOSSARY.md#validation).

This split is how OpenAPI applies the rule for every [API description](../../../GLOSSARY.md#boundary): generate what the module implements or decodes into, and hand-write a Wire type only when the module needs one the generator can't give ([Code generated from an API description](../../architecture/README.md#code-generated-from-an-api-description)). An Avro schema, by contrast, generates its Wire types.

What the compiler cannot see, the [Contract test](../../../GLOSSARY.md#boundary) checks: that each record matches its schema, that every exchange in the tests conforms to the spec, and that every documented response was exercised ([Testing](#testing)).

```mermaid
flowchart LR
    S["spec<br/>src/main/openapi/&lt;module&gt;.yaml"] -- generate --> C["*Contract<br/>interfaces"]
    C -- implements --> R["*Receiver"]
    W["Wire types<br/>hand-written records"] -. named in .-> C
    S -. contract test .-> W
    S -. contract test .-> R
    S -- served as is --> V["viewer, clients,<br/>breaking-change check"]
```

## Where it sits in TTA

- **One spec per inbound HTTP Technology module.** The JSON API has one, the JSON view models have another ([Receivers are the API of the system](../../architecture/README.md#receivers-are-the-api-of-the-system)). The spec lives in its module, next to the Receivers that serve it.
- **Contracts live in the Technology module, never in `core`.** Each is generated into its feature slice, `<root>.feature.<x>`, next to the Receiver that implements it and the Wire types it names: one interface per OpenAPI tag, named `<X>Contract`, and one generator run per feature, which picks the feature's tags ([ADR 0008](../../adr/0008-contracts-in-their-feature-slice.md)). A Contract is a wire contract, not an inbound port: the Receiver implements it and calls the Handler, which stays a concrete class ([ADR 0001](../../adr/0001-no-inbound-port-interfaces.md)). The suffix `Contract` keeps them apart from the `*API` interfaces that ADR rejects. So no cross slice depends on a feature slice, and the Receiver and its Contract form no cycle between slices ([architecture: Slices](../../architecture/README.md#slices)).
- **Wire types stay where they are**: records in the feature slice of their module, or in a cross slice when features share them. The spec names them; nothing moves.
- **The Contract test is split by where tests run.** The structural check of the records is a plain unit test in the Technology module; the checks of real traffic run with the booted tests in the assembly module ([Testing](#testing)).
- **Outbound HTTP is not covered.** A Service that calls another system uses that system's spec; this Technique is about the API the system serves. Messaging is not covered either: a channel to an external system gets an Avro schema in a registry, which generates the Wire types and no Contracts, and AsyncAPI is not used ([Kafka: Schemas](../../technologies/kafka/README.md#schemas)).

## Rules

### The spec

- **OpenAPI 3.1**, YAML, written by hand. 3.1 schemas are JSON Schema, so `type: [string, "null"]`, `const` and `examples` mean what they mean elsewhere.
- **One file per module**, named after the module (`inbound-http-jsonapi.yaml`). It is self-contained: no `$ref` into another module's spec. What two specs both need, each states ([Trade-offs](#trade-offs)).
- **Every operation has an `operationId` and exactly one tag**, the feature's name (`Purchase`, `ReservationUi`). The tag becomes the Contract's name, the `operationId` its method's name.
- **Every documented status is a response the Receiver really gives**, errors included, and every response the Receiver can give is documented. The coverage layer of the Contract test holds both directions.
- **The spec states the [Domain constraints](../../../GLOSSARY.md#validation)** a caller must meet (`minLength`, `minimum`, `pattern`, …), so a caller sees them before the first `400`. Each is then stated twice, in the spec and in the [Domain value](../../../GLOSSARY.md#validation)'s `parse()`, and nothing holds the two together; a test with input the domain accepts but the spec forbids shows where they differ. A test of a domain violation sends input the spec forbids, so it is an [Invalid-input test](../../../GLOSSARY.md#boundary).
- **Every request body schema has an `example`** of a valid request. The Contract test derives its invalid inputs from it.
- **The spec is the API as it is now.** A field or operation that is not implemented yet is not in the committed spec.

### Contracts

- **Generated, never edited, never committed.** They are build output.
- **Interfaces only**: path, verb, media types, parameters, and a return type that leaves the status to the Receiver (a plain response object). No generated models, no generated server stubs, no annotations for validation.
- **One generator run per feature.** Each run picks the feature's tags from the module's one spec and writes their Contracts into the feature's slice. A feature with several tags (a page and its Actions) is one run. A forgotten run or a misspelled tag fails the compile: the Receiver cannot find its Contract.
- **A Receiver implements exactly the Contract of its feature**, and carries no path or verb annotations of its own; they come from the Contract. So a Receiver cannot serve an operation the spec does not have.

### Wire types

- **One record per schema, with the schema's name.** A record's name is unique in its module. Each record an operation names directly is linked to its schema in one place, the generator's configuration ([with Quarkus](quarkus.md#the-generator)).
- **A record matches its schema field for field**: the same names, the same required fields, and a field type the schema's type allows. The structural layer of the Contract test checks it.
- **Input is read as text, output is typed.** The spec always states the type the caller must send (`type: integer`). A record the system reads (a request body, and the records it contains) reads every value field as `String`, a [Text wire type](../../../GLOSSARY.md#validation); so do the generated parameters (path, query, header, form). The Domain value's text parse then reports a wrong type like any other violation ([Validation](../validation/README.md#typed-or-text-wire-type)). A record the system writes (a response body) has the real types.
- **`format: typed` makes one input field typed.** The structural test and the generator then expect the Java type, and the deserializer rejects a wrong type before parsing. It is a vendor format: viewers and clients ignore it.

### Serving the spec

- **The application serves the committed file itself, unchanged**, at `/openapi/<module>.yaml`, in every environment. Callers and tools read the same file the build checked.
- **Nothing generates a second spec from the code.** No annotation scanning, so there is no second truth that could differ from the file.
- **A viewer (Swagger UI) never runs in production**, only in development and tests, listing every module's spec.

### Breaking changes

- **The build compares the spec with its version on the main branch** and fails on a change that breaks a caller: a removed operation, a new required request field, a narrowed type, a removed response field. A breaking change that is intended gets a new version of the operation, or a deliberate exception recorded in the pull request.

## Applying it to a new feature

For a feature `<x>` with tag `<X>` in a module that has adopted the Technique:

1. **Spec.** Add the operations under tag `<X>`, each with its `operationId`, its responses (errors included) and, for a request body, an `example`. Add the schemas.
2. **Wire types.** One record per new schema, with the schema's name, in the feature slice; link each one in the generator configuration.
3. **Generate.** Add one generator run for the feature, naming its tags and its slice ([with Quarkus](quarkus.md#the-generator)). The build generates `<X>Contract` into `<root>.feature.<x>`; a Receiver that does not implement it yet compiles, but the coverage layer fails.
4. **Receiver.** `<X>Receiver implements <X>Contract`: map the records to Domain values, call the Handler, answer every documented status.
5. **Tests.** Booted tests that exercise every operation × documented status; tests that send invalid input on purpose are [Invalid-input tests](../../../GLOSSARY.md#boundary).
6. **Run the build.** It fails until the records, the traffic and the coverage match the spec, and on a breaking change against the main branch.

## Testing

The [Contract test](../../../GLOSSARY.md#boundary) has five layers. Each catches what the one before cannot:

| # | Layer | Catches | Runs |
|---|---|---|---|
| 1 | **compile**: the Receivers implement the generated Contracts | a missing operation, a wrong path, verb or parameter | the build |
| 2 | **structure**: each record against its schema, both ways | a schema without a record, a record without a schema, a missing or extra field, a field whose type the schema does not allow, a required field that is not required | a unit test in the Technology module |
| 3 | **required fields**: for each request schema, its `example` with one required field left out must be rejected, pointing at that field | a required field the Receiver does not check | a booted test in the assembly module |
| 4 | **traffic**: every request and response of every booted test is validated against the spec | a response with an undocumented field, status, header or media type; a request the test sends that the spec forbids | a filter on the HTTP test client in the assembly module |
| 5 | **coverage**: every operation × documented status was exercised, and nothing undocumented was seen | a documented response no test produces, an exchange the spec does not describe | a test that runs last in the assembly module |

How they are kept honest:

- **Layers 2 and 3 are derived from the spec**, not written per feature. A new schema or a new required field is checked the moment it is in the spec.
- **Layer 4 needs no new tests.** It rides on the booted tests each feature has anyway ([architecture: Testing](../../architecture/README.md)). A test that sends input the spec forbids on purpose (a missing field, a wrong type, an unknown path) is marked an Invalid-input test: its request is not validated, and its exchange does not count as undocumented. Its response is still validated where the spec documents it, so a `400` must still be documented problem details. A response no spec can document (a global mapper's `405`, an unknown path) is skipped.
- **Layer 5 makes layer 4 complete.** Without it, a status no test produces would never be checked. It also fails when an exchange matches no operation of any spec, unless an Invalid-input test made it.
- **Layer 1 plus layer 5** cover the server's side of a breaking change; the breaking-change check covers the callers' side.

## Trade-offs

- **Spec-first over code-first.** Code-first (the server scans its JAX-RS annotations and records and generates the spec) needs no file to keep in step, but the spec is then whatever the code says: a renamed record field changes the API silently, a Text wire type documents `string` unless every field is annotated with the type the contract promises, and the spec cannot be reviewed before the code exists. Spec-first makes the API a reviewed artifact, and the generated Contracts and the Contract test keep the code honest. The price is two places to change (spec and record) and a test suite that holds them together.
- **Hand-written Wire types over generated models.** Generated models remove layer 2, but bring the generator's class style into the module, cannot read a field as text while the spec says integer, and make each Domain value's parse depend on generated code. The structural test is about 130 lines, written once per project.
- **The build names the features.** Each feature with Contracts adds a generator run to every module that serves it (about 8 lines of pom, and some 50 ms of build), where every other part of TTA adds a feature without touching the build. The alternative, all Contracts in one cross slice, needs nothing per feature, but makes a cross slice depend on feature slices and leaves a package cycle ([ADR 0008](../../adr/0008-contracts-in-their-feature-slice.md)).
- **Every request body schema needs an `example`.** That costs a few lines per schema, and the example is also what a viewer shows a caller first.
- **The spec repeats what two modules share.** The problem schemas appear in the JSON API's spec and, for an Action's `400` and `409`, in the view models' spec ([ADR 0005](../../adr/0005-form-errors-are-problem-details.md)); the view models' `404`, `405` and `5xx` are not documented, since their caller is the system's own browser code, which never shows them ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)). There is no shared-schema file: a `$ref` into another module would tie the modules' versions and the breaking-change check together for one small schema.
- **The breaking-change check compares with the main branch, not with what is deployed.** For a system deployed from the main branch they are the same; one that keeps several versions in production needs to compare with each.
- **TypeSpec** (a typed language that compiles to OpenAPI) gives a shorter, checked source with reusable models. It was left out: a second language and toolchain, and the reviewed artifact would be the TypeSpec, not the OpenAPI callers read. Worth a look when many modules share many models.
- **No designer.** Apicurio Studio is deprecated; its editor now lives in the Apicurio Registry (3.1+) Designer, which needs a registry. An IDE with OpenAPI support edits the YAML and checks it as it is typed.

## Sources

- [OpenAPI Specification 3.1.1](https://spec.openapis.org/oas/v3.1.1.html).
- [OpenAPI Generator](https://openapi-generator.tech/), the [`jaxrs-spec` generator](https://openapi-generator.tech/docs/generators/jaxrs-spec/) and its [type and schema mappings](https://openapi-generator.tech/docs/customization/#type-mappings-and-import-mappings).
- [swagger-request-validator](https://bitbucket.org/atlassian/swagger-request-validator) (Atlassian), the RestAssured module.
- [oasdiff](https://github.com/oasdiff/oasdiff), breaking-change detection.
- [openapi-typescript](https://openapi-ts.dev/).
- [TypeSpec](https://typespec.io/); [Apicurio Registry](https://www.apicur.io/registry/).
- Prototypes, 2026-12: the generated Contracts with hand-written records and the five layers (Quarkus 3.33, openapi-generator 7.28.0, swagger-request-validator 3.0.0); serving two specs from two modules; openapi-typescript and typed helpers for the view models (TypeScript 7.0.2).
