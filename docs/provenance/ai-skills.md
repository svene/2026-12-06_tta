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
| the rest | pending: techniques/validation, technologies/http-json-vm |

## Not yet covered

GLOSSARY.md, htmx-hono/, playwright/: pending, with their Technologies and Techniques.
