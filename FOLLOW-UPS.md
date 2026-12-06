# Follow-ups in other repos

Changes the other repos need once this repo holds the definition of TTA. To be done at the end, then turned into an issue.

- **svene/2026-11-17_ai-skills**
  - GLOSSARY.md: "Triptych architecture … Defined in detail by its Technique skill" should point here instead.
  - GLOSSARY.md: "Technique" includes "an architecture" and is used for technologies (Kafka); here TTA is the umbrella, and Technique ≠ Technology. Align.
  - `tta/skills/triptych/SKILL.md`: keep how to apply and check the architecture; link here for the definition.
  - `tta/skills/kafka/`: SKILL.md "The technique" and `references/unprocessable-messages.md` link here ([Kafka](docs/technologies/kafka/README.md)) for the rules and background instead of the demo's `kafka-unprocessable-messages.md`; PROVENANCE.md points at this repo as the definition.
  - `tta/skills/triptych/SKILL.md` says "A Handler calls SPIs and `cross` code, never another Handler", and its conformance check flags "a Handler injecting or calling another Handler". Here a Handler may call a Handler in a cross slice (the demo's cart Handler calls the purchase Handler). Narrow both to Handlers in feature slices.
- **svene/2026-11-17_ai-skills**, `tta/skills/htmx-hono/`: SKILL.md "The technique" links here ([htmx + Hono](docs/techniques/htmx-hono/README.md), [HTTP with JSON view models](docs/technologies/http-json-vm/README.md)) for the rules and background; checklist row 17 expects the README's Architecture link to point here, not at the hono repo's `architecture.md`.
- **svene/2026-11-29_tta-scaffolder**: the generated README's `## Architecture` link for htmx-hono points at [htmx + Hono](docs/techniques/htmx-hono/README.md); `HtmxHonoConventionsTest` (row 17) follows.
- **svene/2026-11-17_ai-skills**, `tta/skills/playwright/`: SKILL.md "The technique" and `references/writing-specs.md` link here ([End-to-end testing](docs/techniques/e2e-testing/README.md), [with Quarkus](docs/techniques/e2e-testing/quarkus.md)) for the rules and background; the checklist's README-link row expects this repo, not the hono repo's `development.md`.
- **svene/2026-11-29_tta-scaffolder**: the generated README's `## Architecture` link for playwright points at [End-to-end testing](docs/techniques/e2e-testing/README.md) instead of the hono repo's `development.md#end-to-end-tests`; `PlaywrightConventionsTest.end_to_end_guide_stays_linked_from_the_architecture_section` follows.
- **svene/2026-11-29_tta-scaffolder**: README "Background" and references: link here.
- **svene/2026-11-29_tta-scaffolder**: the generated `docs/kafka-messaging.md` links to [Kafka](docs/technologies/kafka/README.md) for the rules and the failure-strategy trade-off (standard DLQ vs fail-stop).
- **svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech**: push the 10 local commits (up to 07dadee). The provenance and source links here pin 07dadee, which holds the validation tutorials; origin is at b2f8493.
- **Source repos** (2026-07-26_quarkus-hexagon-demo-mm-per-tech, 2026-07-03_quarkus_triptych-architecture-demo-sm, 2026-09-03_hypermedia-quarkus-browser-hono): note that their general docs moved here (in the demo also `docs/architecture/virtual-threads-*.md`; the Javadoc of `AsyncEvents` points at `virtual-threads-in-this-project.md`).
- **svene/2026-11-29_tta-scaffolder**: its Kafka Receivers use `@Blocking`, and `KafkaConventionsTest.retried_consumers_are_blocking` requires it. The [virtual-threads Technique](docs/techniques/virtual-threads/README.md) forbids platform worker threads. Offer the Technique (`@RunOnVirtualThread`, `smallrye.messaging.worker.<virtual-thread>.max-concurrency=1`, its architecture rules), or document that a generated project doesn't adopt it.
- **svene/2026-11-29_tta-scaffolder**: its "Techniques" (kafka, htmx-hono, validation, playwright) mix Technologies and Techniques. Consider renaming once the terms are settled here.
