# svene/2026-11-17_ai-skills @ 544d9fe

The skills keep how to apply and check TTA; this repo takes the definition. Facts that only steer an agent (confirm, never commit, report) stay in the skills and are not listed.

## plugins/tta/skills/triptych/

| Section | Destination |
|---|---|
| SKILL.md: The architecture (modules, packages, roles, renaming, rules, tests) | [architecture](../architecture/README.md), [Quarkus + Maven](../architecture/quarkus-maven.md), [coming from hexagonal](../architecture/coming-from-hexagonal.md). "A Handler calls … never another Handler": refined here to "never one in a feature slice" (see [FOLLOW-UPS](../../FOLLOW-UPS.md)) |
| SKILL.md: Feature slices | [Quarkus + Maven: Adding a feature](../architecture/quarkus-maven.md#adding-a-feature) |
| SKILL.md: Inputs, Precondition, A new Technology module | stay in the skill (scaffolder workflow) |
| references/technology-module.md | [Quarkus + Maven: Adding a Technology module](../architecture/quarkus-maven.md#adding-a-technology-module) |
| references/conformance-check.md | its checks: [architecture: Rules](../architecture/README.md#rules), [Quarkus + Maven](../architecture/quarkus-maven.md); the procedure stays in the skill |

## plugins/tta/skills/kafka/

| Section | Destination |
|---|---|
| SKILL.md: The technique (adapter shape, DLQ, broker, Emitter vs `KafkaProducer`, with htmx-hono) | [Kafka](../technologies/kafka/README.md), [Kafka with Quarkus](../technologies/kafka/quarkus.md) |
| SKILL.md: Steps 1–3, 5, 6 (precondition, patch, apply, verify, report) | stay in the skill (scaffolder workflow) |
| SKILL.md: Step 4, the 12-row checklist | [Kafka: What enforces them](../technologies/kafka/README.md#what-enforces-them); row 12 (`docs/kafka-messaging.md` kept) is about the generated project: [Kafka with Quarkus: Conventions test](../technologies/kafka/quarkus.md#conventions-test) |
| references/unprocessable-messages.md | [Kafka: Unprocessable and invalid messages](../technologies/kafka/README.md#unprocessable-and-invalid-messages), [Kafka with validation](../technologies/kafka/validation.md), [Kafka with Quarkus: DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics), [Testing](../technologies/kafka/README.md#testing) |
| references/conformance-check.md | its checks: as step 4; the procedure stays in the skill |
| PROVENANCE.md (changes made when copying from the demo) | [Kafka: Trade-offs](../technologies/kafka/README.md#trade-offs) (failure strategy), [Kafka with Quarkus: DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics) (`@Blocking`, package of `UnprocessableMessageException`), [Kafka with validation](../technologies/kafka/validation.md) (`<OP>_INVALID` and optional DLQ); the `order` example: [Kafka with Quarkus](../technologies/kafka/quarkus.md) |

## plugins/tta/skills/validation/

| Section | Destination |
|---|---|
| references/boundaries/http-jsonapi.md | [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md) (scaffolder realisation, shared mappers, test) |
| references/boundaries/http-json-vm.md | [HTTP JSON view models with validation](../technologies/http-json-vm/validation.md) |
| SKILL.md: The technique (the domain value, `parse()`, the sealed result, the shared plumbing) | [validation: What it is](../techniques/validation/README.md#what-it-is), [Rules](../techniques/validation/README.md#rules), [Validation with Quarkus](../techniques/validation/quarkus.md) |
| SKILL.md: Boundaries (the table and the invalid branch per boundary) | [Where it sits in TTA](../techniques/validation/README.md#where-it-sits-in-tta), [Each boundary decides the invalid branch](../techniques/validation/README.md#each-boundary-decides-the-invalid-branch), the Technologies' validation pages |
| SKILL.md: the checklist | [Enforcement](../techniques/validation/README.md#enforcement), [Validation with Quarkus: Enforcement](../techniques/validation/quarkus.md#enforcement) |
| SKILL.md: Inputs, Steps (precondition, patch, apply, verify, report) | stay in the skill (scaffolder workflow) |
| references/conformance-check.md | its checks: [Enforcement](../techniques/validation/README.md#enforcement); the procedure stays in the skill |
| references/existing-project.md | [Converting an existing endpoint](../techniques/validation/README.md#converting-an-existing-endpoint) |
| references/boundaries/in-process-events.md | [In-process events](../techniques/validation/README.md#in-process-events) |
| references/boundaries/new-boundary.md | [A new boundary](../techniques/validation/README.md#a-new-boundary) |
| PROVENANCE.md (changes made when copying from the demo) | the logging names and the `400` body: [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md), [Kafka with validation](../technologies/kafka/validation.md), [Logging](../techniques/validation/README.md#logging); `ConstructorValidation`, `FieldViolation`: [Validation with Quarkus](../techniques/validation/quarkus.md#the-shared-plumbing) |

## Not yet covered

## plugins/tta/skills/htmx-hono/

| Section | Destination |
|---|---|
| SKILL.md: The technique, the wire (reads, writes, `400` with the form's envelope, `HX-Redirect`, `*VM` records, the demo `validate()`) | [HTTP with JSON view models: Rules](../technologies/http-json-vm/README.md#rules), [with Quarkus](../technologies/http-json-vm/quarkus.md), [with validation](../technologies/http-json-vm/validation.md) |
| SKILL.md: The technique, the browser side (file table, templates, Bulma, gotchas, dev loop) | the generated names (`routes.ts` `satisfies`, `api.ts`, `generated/types/`), the unchecked `hx-*` verb: [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript); `#error-banner`: [The static shell](../technologies/http-json-vm/quarkus.md#the-static-shell); the rest: pending: techniques/htmx-hono |
| SKILL.md: The technique, Build | [with Quarkus: Node in the Maven build](../technologies/http-json-vm/quarkus.md#node-in-the-maven-build); the bundle's location: pending: techniques/htmx-hono |
| SKILL.md: Inputs, Steps 1–3, 5, 6 | stay in the skill (scaffolder workflow) |
| SKILL.md: Step 4, the 17-row checklist | rows 1–7, 14, 16: [What enforces them](../technologies/http-json-vm/README.md#what-enforces-them); rows 8–13, 15, 17: pending: techniques/htmx-hono |
| references/add-page.md | [Applying it to a new feature](../technologies/http-json-vm/README.md#applying-it-to-a-new-feature); its browser steps: pending: techniques/htmx-hono |
| references/conformance-check.md | its checks: as step 4; the procedure stays in the skill |
| PROVENANCE.md (changes made when copying from the hono repo) | layout, names, dispatch, mutation URLs, errors: [with Quarkus](../technologies/http-json-vm/quarkus.md) (The hono repo's variant, Java to TypeScript), [Trade-offs](../technologies/http-json-vm/README.md#trade-offs); Node build: [Node in the Maven build](../technologies/http-json-vm/quarkus.md#node-in-the-maven-build); htmx and Bulma vendoring, `hx-hono.ts` envelope check, dropped hero/Alpine/icons: pending: techniques/htmx-hono; the Playwright specs: pending: techniques/e2e-testing |

## Not yet covered

## plugins/tta/skills/htmx-hono/

| Section | Destination |
|---|---|
| the wire: `{route, vm}` envelope, component routes vs actions, `204` + `HX-Trigger`, `400` envelope, Java as the source of truth, the generated types and action URLs, the type check in the build; checklist rows 1–7, 14, 16 | [HTTP with JSON view models](../technologies/http-json-vm/README.md) ([What enforces them](../technologies/http-json-vm/README.md#what-enforces-them)), [with Quarkus](../technologies/http-json-vm/quarkus.md) |
| the browser side (extension, templates, bundle, dev loop); checklist rows 8–13, 15, 17 | pending: techniques/htmx-hono |
| Steps (precondition, patch, apply, verify, report) | stay in the skill (scaffolder workflow) |

## Not yet covered

GLOSSARY.md, playwright/: pending, with their Technologies and Techniques. The UI terms of GLOSSARY.md are in this repo's [glossary](../../GLOSSARY.md#ui).
