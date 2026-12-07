# Follow-ups

Changes the other repos need now that this repo holds the definition of TTA, and topics this repo itself will take up later. This file holds the detail; the tracking issues hold one checkbox per item of the other repos: [#1](https://github.com/svene/2026-12-06_tta/issues/1) (done) for pointing them here, [#2](https://github.com/svene/2026-12-06_tta/issues/2) for the validation wire types and unreadable-body mappers. A session working in that repo makes the change and reports its commit; the coordinating session in this repo ticks the box.

## svene/2026-11-17_ai-skills

- GLOSSARY.md: "Triptych architecture … Defined in detail by its Technique skill" points here instead.
- GLOSSARY.md: "Technique" includes "an architecture" and is used for Technologies (Kafka). Here TTA is the umbrella, and a Technique is not a Technology ([glossary](GLOSSARY.md#the-architecture)). Align.
- `tta/skills/triptych/SKILL.md`: keep how to apply and check the architecture; link here ([The architecture](docs/architecture/README.md)) for the definition.
- `tta/skills/triptych/SKILL.md` says "A Handler calls SPIs and `cross` code, never another Handler", and its conformance check flags "a Handler injecting or calling another Handler". Here a Handler may call a Handler in a cross slice (the demo's cart Handler calls the purchase Handler). Narrow both to Handlers in feature slices.
- `tta/skills/kafka/`: SKILL.md "The technique" and `references/unprocessable-messages.md` link here ([Kafka](docs/technologies/kafka/README.md)) for the rules and background instead of the demo's `kafka-unprocessable-messages.md`; PROVENANCE.md points at this repo as the definition.
- `tta/skills/validation/`: SKILL.md "The technique" links here ([Validation](docs/techniques/validation/README.md)) for the rules and background.
- `tta/skills/htmx-hono/`: SKILL.md "The technique" links here ([htmx + Hono](docs/techniques/htmx-hono/README.md), [HTTP with JSON view models](docs/technologies/http-json-vm/README.md)) for the rules and background; checklist row 17 expects the README's Architecture link to point here, not at the hono repo's `architecture.md`.
- `tta/skills/playwright/`: SKILL.md "The technique" and `references/writing-specs.md` link here ([End-to-end testing](docs/techniques/e2e-testing/README.md), [with Quarkus](docs/techniques/e2e-testing/quarkus.md)) for the rules and background; the checklist's README-link row expects this repo, not the hono repo's `development.md`.
- `tta/skills/validation/references/boundaries/http-jsonapi.md`: describe both wire types ([Typed or text wire type](docs/techniques/validation/README.md#typed-or-text-wire-type)), recommending the Text wire type; the two per-Receiver unreadable-body mappers ([Both: a body that cannot be read](docs/technologies/http-jsonapi/validation.md#both-a-body-that-cannot-be-read)); the terms Wire type, Typed wire type and Text wire type instead of DTO; the `R<SHORT-NAME>` refs of the Technique's Rejected alternatives where the skill cites them.
- After the Scaffolder release that carries its new README links (0.7.1 or 0.8.0): bump `TTA_VERSION` in `plugins/tta/skill-tests/versions.env` and, with it, the `development.md#end-to-end-tests` grep in `skill-tests/playwright/common-check.sh`.

## svene/2026-11-29_tta-scaffolder

- README "Background" and references: link here ([README](README.md)) as the definition of TTA.
- The generated README's `## Architecture` link for htmx-hono points at [htmx + Hono](docs/techniques/htmx-hono/README.md); `HtmxHonoConventionsTest` (row 17) follows.
- The generated README's `## Architecture` link for playwright points at [End-to-end testing](docs/techniques/e2e-testing/README.md) instead of the hono repo's `development.md#end-to-end-tests`; `PlaywrightConventionsTest.end_to_end_guide_stays_linked_from_the_architecture_section` follows.
- The generated `docs/kafka-messaging.md` links to [Kafka](docs/technologies/kafka/README.md) for the rules and the failure-strategy trade-off (standard DLQ vs fail-stop).
- Its Kafka Receivers use `@Blocking`, and `KafkaConventionsTest.retried_consumers_are_blocking` requires it. The [virtual-threads Technique](docs/techniques/virtual-threads/README.md) forbids platform worker threads. Offer the Technique (`@RunOnVirtualThread`, `smallrye.messaging.worker.<virtual-thread>.max-concurrency=1`, its architecture rules), or document that a generated project doesn't adopt it.
- Its "Techniques" (kafka, htmx-hono, validation, playwright) mix Technologies and Techniques. Consider renaming to the terms of this repo's [glossary](GLOSSARY.md).
- The generated README's `## Architecture` section still links the demo repos for "Triptych concepts", "Hexagonal → Triptych naming" and "Input validation". Point them at [The architecture](docs/architecture/README.md), [Coming from hexagonal](docs/architecture/coming-from-hexagonal.md) and [Validation](docs/techniques/validation/README.md); `ValidationConventionsTest` (expects a link ending in `validation.md`) and any ai-skills checklist row on these links follow.
- Validation, JSON API: every Receiver that reads a JSON body declares the two `@ServerExceptionMapper` methods for an unreadable body, delegating to a shared `cross.jsonapi.JsonInputErrors` and answering through `BadRequest.of(LOG, "JSON_UNREADABLE", …)` (`body: must be valid JSON`, `<field>: must be a single value`); an architecture test requires them. Details: [Both: a body that cannot be read](docs/technologies/http-jsonapi/validation.md#both-a-body-that-cannot-be-read). Verified in a prototype on the generated project.
- Validation templates and generated docs: say "Text wire type" / "Wire type" instead of "all-text DTO" / "DTO" ([glossary](GLOSSARY.md#validation)).

## Source repos

- **svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech**: note that its general docs moved here, including `docs/architecture/virtual-threads-*.md`; the Javadoc of `AsyncEvents` points at `virtual-threads-in-this-project.md`.
- **svene/2026-07-03_quarkus_triptych-architecture-demo-sm**: note that its general docs moved here.
- **svene/2026-09-03_hypermedia-quarkus-browser-hono**: note that its general docs moved here (architecture.md, development.md: htmx + Hono and end-to-end tests).

## Open topics in this repo

- **OpenAPI.** Code-first or spec-first; with a Text wire type, how a generated spec still states the contract's types (e.g. `@Schema(type = INTEGER)` per field, see the Trade-offs in [Validation](docs/techniques/validation/README.md#trade-offs)); the error body format (RFC 9457 problem details vs `[{field, message}]`).
- **Code generation for the domain-value boilerplate.** Each Domain value repeats the constructor lookups, `parse()`, the text overload's private constructor and the sealed `ParsedXxx`. Two options, the cheaper first:
  - a helper that derives the canonical constructor from the record's components (`ConstructorValidation.requireValid(Reservation.class, …)` via `getRecordComponents()`), removing the per-record constructor constants;
  - an annotation processor that generates `ParsedXxx` and the `parse()` methods (as statics on the interface) from the annotated record.
  Hard to reverse, so an ADR. Not for the unreadable-body mappers: decided to keep them hand-written.
