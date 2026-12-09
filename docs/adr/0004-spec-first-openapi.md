# Spec-first OpenAPI: generated Contracts, hand-written Wire types

When a project applies the [OpenAPI Technique](../techniques/openapi/README.md), each inbound HTTP Technology module's API is written first, as a hand-written OpenAPI 3.1 document committed in the module, and the code is held to it. openapi-generator (`jaxrs-spec`) generates from it only interfaces, the Contracts, which the Receivers implement; the Wire types stay hand-written records, linked to their schemas by the generator's `schemaMappings` and checked against them by a structural test. A Contract test validates every booted test's exchanges against the spec and fails on a documented response no test produced. The build compares the spec with its version on the main branch and fails on a breaking change. For the view models, openapi-typescript generates the browser's types from the same spec, replacing typescript-generator.

Two things here look odd against the rest of TTA. The Contracts are interfaces with one implementation each, which [ADR 0001](0001-no-inbound-port-interfaces.md) removed from the core as ceremony; they are kept because they invert something real: the spec, not the Receiver, decides the paths, verbs and parameters, and a Receiver cannot serve what the spec lacks. They live in the module's cross slice and are named `*Contract`, not `*API`, so they are never mistaken for ports of the core. And the spec states types (`type: integer`) that the Java side reads as text, because the [Text wire type](../../GLOSSARY.md#validation) is how TTA reports a wrong type as a validation error; the spec is what callers must send, not how the module reads it.

## Considered options

- **Code-first** (SmallRye OpenAPI scans the JAX-RS annotations and records): no file to keep in step, but the API becomes whatever the code says, a Text wire type documents every field as `string` unless annotated, and the spec cannot be reviewed before the code exists. Rejected.
- **Generated models** (openapi-generator writes the records too): no structural test, but the generator's class style enters the module, a field cannot be read as text while the spec says integer, and each Domain value's parse would depend on generated code. Rejected.
- **TypeSpec as the source**, compiled to OpenAPI: a shorter, typed source, but a second language and toolchain, and the reviewed artifact would not be the document callers read. Rejected for now; worth a look when many modules share many models.
- **OpenAPI 3.0**: better tool support in places, but its schemas are not JSON Schema (`nullable`, no `const`), and the view models' Envelopes need `const`. 3.1 chosen.

## Consequences

- The spec and the records are two places to change; the structural test and the Contract test keep them together.
- Every request body schema needs an `example`, from which the Contract test derives its invalid inputs.
- For the view models, the spec replaces Java as the source of truth: the route-name enum, the boot-time route table and typescript-generator go ([HTTP JSON view models with OpenAPI](../technologies/http-json-vm/openapi.md)).
- The Technique is optional. Without it, the JSON API has no spec, and the view models keep Java as the source of truth.
