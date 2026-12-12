# Generated Contracts sit in their feature slice, one generator run per feature

A Technology module that applies the [OpenAPI Technique](../techniques/openapi/README.md) generates its [Contracts](../../GLOSSARY.md#boundary) with one generator run per feature: each run picks the feature's tags from the module's one spec and writes their Contracts into the feature's slice, `<root>.feature.<x>`, next to the Receiver that implements them and the Wire types they name. This holds in every module that has Contracts, also where a Contract names no feature type (the JSON view models). It replaces the layout of [ADR 0004](0004-spec-first-openapi.md), where all of a module's Contracts were generated into one cross slice.

With it, two rules of the [Slices](../architecture/README.md#slices) hold for every TTA project without exception: **no cross slice depends on a feature slice**, and **slices are free of cycles**. The old layout broke both. A Contract names its feature's Wire types, so the cross slice that held it depended on a feature slice, an exception the docs stated and no test checked. And the feature's Receiver implements the Contract, so the two slices formed a cycle (`cross.jsonapi → feature.reservation → cross.jsonapi`). Both rules are architecture tests now.

It looks odd because a module's build then names its features: each feature adds a generator execution to the pom of every module with Contracts for it, about 8 lines, while every other part of TTA adds a feature without touching the build ([ADR 0002](0002-module-per-technology.md)).

## Considered options

- **Keep one cross slice for the Contracts** (ADR 0004): one execution per module and nothing to add per feature, but the slice direction keeps its exception and the package cycle stays. Rejected.
- **A slice kind of its own for generated Contracts** (`contract.<y>`, say), allowed to use feature slices: every cross slice keeps the rule and an architecture test could check the new kind, but it adds a concept with a rule of its own and keeps the cycle (the Receiver implements the Contract, which names the Receiver's records). Rejected.
- **One generator run per feature, into the feature slice.** No new concept and no exception; the Contract sits where its feature's other classes are. Chosen.

## Consequences

- Each feature with Contracts adds one generator execution per module, which sets only the feature's tags (`apisToGenerate`) and its package (`apiPackage`); the shared configuration sits at plugin level ([OpenAPI with Quarkus](../techniques/openapi/quarkus.md#the-generator)). A feature with several tags (a page and its Actions) is one execution.
- About 40 to 65 ms of generation per further execution, after a first one of under a second; lost in the noise of a full build (a prototype on Quarkus, 2026-12, with 1 and 10 features).
- A forgotten execution or a misspelled tag is not reported by the generator; the build fails at compile time, because the Receiver cannot find `<X>Contract`. No extra check covers it. A tag that no execution names and no Receiver implements goes unnoticed.
- The architecture test gains "no cross slice depends on a feature slice" and "slices are free of cycles" ([Quarkus + Maven: Architecture tests](../architecture/quarkus-maven.md#architecture-tests)). Code that broke them under the old layout, not only Contracts, now fails the build.
- Generated message classes are not Contracts and are not covered: an Avro class is a Wire type and stays in its Technology module ([Code generated from an API description](../architecture/README.md#code-generated-from-an-api-description)).
