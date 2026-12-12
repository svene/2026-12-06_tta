# History

Follow-ups that are done, moved here from [FOLLOW-UPS.md](FOLLOW-UPS.md) or their GitHub issue with their wording kept. Each item's tracking issue holds the link to its commit or PR. Links point at the docs as they are now.

## svene/2026-11-17_ai-skills

Pointing the skills here ([#1](https://github.com/svene/2026-12-06_tta/issues/1)):

- GLOSSARY.md: "Triptych architecture … Defined in detail by its Technique skill" points here instead.
- GLOSSARY.md: "Technique" includes "an architecture" and is used for Technologies (Kafka). Here TTA is the umbrella, and a Technique is not a Technology ([glossary](GLOSSARY.md#the-architecture)). Align.
- `tta/skills/triptych/SKILL.md`: keep how to apply and check the architecture; link here ([The architecture](docs/architecture/README.md)) for the definition.
- `tta/skills/triptych/SKILL.md` says "A Handler calls SPIs and `cross` code, never another Handler", and its conformance check flags "a Handler injecting or calling another Handler". Here a Handler may call a Handler in a cross slice (the demo's cart Handler calls the purchase Handler). Narrow both to Handlers in feature slices.
- `tta/skills/kafka/`: SKILL.md "The technique" and `references/unprocessable-messages.md` link here ([Kafka](docs/technologies/kafka/README.md)) for the rules and background instead of the demo's `kafka-unprocessable-messages.md`; PROVENANCE.md points at this repo as the definition.
- `tta/skills/validation/`: SKILL.md "The technique" links here ([Validation](docs/techniques/validation/README.md)) for the rules and background.
- `tta/skills/htmx-hono/`: SKILL.md "The technique" links here ([htmx + Hono](docs/techniques/htmx-hono/README.md), [HTTP with JSON view models](docs/technologies/http-json-vm/README.md)) for the rules and background; checklist row 17 expects the README's Architecture link to point here, not at the hono repo's `architecture.md`.
- `tta/skills/playwright/`: SKILL.md "The technique" and `references/writing-specs.md` link here ([End-to-end testing](docs/techniques/e2e-testing/README.md), [with Quarkus](docs/techniques/e2e-testing/quarkus.md)) for the rules and background; the checklist's README-link row expects this repo, not the hono repo's `development.md`.
- After the Scaffolder release that carries its new README links (0.7.1 or 0.8.0): bump `TTA_VERSION` in `plugins/tta/skill-tests/versions.env` and, with it, the `development.md#end-to-end-tests` grep in `skill-tests/playwright/common-check.sh`.

Wire types ([#2](https://github.com/svene/2026-12-06_tta/issues/2)) and problem details ([#3](https://github.com/svene/2026-12-06_tta/issues/3)):

- `tta/skills/validation/references/boundaries/http-jsonapi.md`: describe both wire types ([Typed or text wire type](docs/techniques/validation/README.md#typed-or-text-wire-type)), recommending the Text wire type; the two per-Receiver unreadable-body mappers ([Both: a body that cannot be read](docs/technologies/http-jsonapi/validation.md#both-a-body-that-cannot-be-read)); the terms Wire type, Typed wire type and Text wire type instead of DTO; the `R<SHORT-NAME>` refs of the Technique's Rejected alternatives where the skill cites them.
- Problem details ([ADR 0003](docs/adr/0003-http-errors-are-problem-details.md)): `tta/skills/validation/references/boundaries/http-jsonapi.md` and the validation checklist describe the `400` as `application/problem+json` with `errors: [{detail, pointer}]`, built through `ProblemResponse`, and the arch-test row as `json_api_answers_errors_through_problem_response`; `tta/skills/htmx-hono` checklist row 10 also flags a problem details response that is swapped ([htmx + Hono: The extension](docs/techniques/htmx-hono/README.md#the-extension)).
- The JSON API's two error rules (`json_api_answers_errors_through_problem_response`, `json_api_receivers_map_unreadable_bodies`) are rules of the architecture, not of validation ([Architecture tests](docs/architecture/quarkus-maven.md#architecture-tests)): move validation checklist rows 10 and 16 to the triptych skill's conformance check, with the row counts and expected results. The global mappers answer every `4xx` and `5xx` to a JSON caller, a wildcard `Accept` does not count, and an unreadable-body mapper hands any other `WebApplicationException` to the same code ([Errors are problem details](docs/technologies/http-jsonapi/README.md#errors-are-problem-details)); the htmx-hono row 10 can name the `ctx.swap = "none"` hook ([The extension](docs/techniques/htmx-hono/README.md#the-extension)).

## svene/2026-11-29_tta-scaffolder

Pointing the Scaffolder here ([#1](https://github.com/svene/2026-12-06_tta/issues/1)):

- README "Background" and references: link here ([README](README.md)) as the definition of TTA.
- The generated README's `## Architecture` link for htmx-hono points at [htmx + Hono](docs/techniques/htmx-hono/README.md); `HtmxHonoConventionsTest` (row 17) follows.
- The generated README's `## Architecture` link for playwright points at [End-to-end testing](docs/techniques/e2e-testing/README.md) instead of the hono repo's `development.md#end-to-end-tests`; `PlaywrightConventionsTest.end_to_end_guide_stays_linked_from_the_architecture_section` follows.
- The generated `docs/kafka-messaging.md` links to [Kafka](docs/technologies/kafka/README.md) for the rules and the failure-strategy trade-off (standard DLQ vs fail-stop).
- Its Kafka Receivers use `@Blocking`, and `KafkaConventionsTest.retried_consumers_are_blocking` requires it. The [virtual-threads Technique](docs/techniques/virtual-threads/README.md) forbids platform worker threads. Offer the Technique (`@RunOnVirtualThread`, `smallrye.messaging.worker.<virtual-thread>.max-concurrency=1`, its architecture rules), or document that a generated project doesn't adopt it.
- Its "Techniques" (kafka, htmx-hono, validation, playwright) mix Technologies and Techniques. Consider renaming to the terms of this repo's [glossary](GLOSSARY.md).
- The generated README's `## Architecture` section still links the demo repos for "Triptych concepts", "Hexagonal → Triptych naming" and "Input validation". Point them at [The architecture](docs/architecture/README.md), [Coming from hexagonal](docs/architecture/coming-from-hexagonal.md) and [Validation](docs/techniques/validation/README.md); `ValidationConventionsTest` (expects a link ending in `validation.md`) and any ai-skills checklist row on these links follow.

Wire types and unreadable bodies ([#2](https://github.com/svene/2026-12-06_tta/issues/2)):

- Validation, JSON API: every Receiver that reads a JSON body declares the two `@ServerExceptionMapper` methods for an unreadable body, delegating to a shared `cross.jsonapi.JsonInputErrors` and answering through `ProblemResponse.invalidInput(LOG, "JSON_UNREADABLE", …)` of the problem details item below (`must be valid JSON` at pointer `#`, `must be a single value` at the field's pointer); the architecture test `json_api_receivers_map_unreadable_bodies` requires them. Details: [Both: a body that cannot be read](docs/technologies/http-jsonapi/validation.md#both-a-body-that-cannot-be-read). Verified in a prototype on the generated project.
- Validation templates and generated docs: say "Text wire type" / "Wire type" instead of "all-text DTO" / "DTO" ([glossary](GLOSSARY.md#validation)).

Problem details ([#3](https://github.com/svene/2026-12-06_tta/issues/3)):

- Problem details ([ADR 0003](docs/adr/0003-http-errors-are-problem-details.md), [HTTP JSON API: errors are problem details](docs/technologies/http-jsonapi/README.md#errors-are-problem-details)):
  - core: `FieldViolation(List<String> path, String message)` with `field()` as the last node and `ofItem(list, index, …)` for list items, ordered by path ([Validation with Quarkus](docs/techniques/validation/quarkus.md#the-shared-plumbing)); the Kafka log keeps using the field (`FormErrors` goes, see the form errors item below);
  - `inbound-http-jsonapi`, `cross.jsonapi`: `ProblemDetail` (with the nested `Error(detail, pointer)`), `ProblemType` (`INVALID_INPUT`, one constant per Business rule, base URI from `problem.base-uri`) and `ProblemResponse.invalidInput` / `ProblemResponse.of` replace `ViolationJson` and `BadRequest`; the Receivers, the unreadable-body mappers (pointer `#` for the whole body) and their tests follow, with the content type `application/problem+json`;
  - global `404`, `405` and `500` mappers in the assembly module that answer problem details only when the request's `Accept` admits `application/json` or `application/problem+json`. Not yet verified with Quarkus: check in a prototype that they apply to the view-model module, leave an HTML request alone, and don't override the resource-local unreadable-body mappers;
  - the architecture test `json_api_answers_bad_requests_through_bad_request` becomes `json_api_answers_errors_through_problem_response`. It and `json_api_receivers_map_unreadable_bodies` move from `ValidationArchitectureTest` to the triptych layer's `ArchitectureTest`, so a project without `--validation` has them too ([Architecture tests](docs/architecture/quarkus-maven.md#architecture-tests));
  - the global mappers answer any other `WebApplicationException` (`406`, `415`, …) with its status as problem details, and an unreadable-body mapper's fallback for any other `WebApplicationException` (e.g. a `NotFoundException` the Receiver throws) uses the same code instead of `e.getResponse()`; a test each;
  - htmx-hono templates: the extension never swaps an `application/problem+json` response and marks the element failed; verify which htmx 4 hook stops the swap of a `4xx`. `HtmxHonoConventionsTest` row 10 as far as it can check it.

Library modules (0.14.0):

- Library modules ([ADR 0007](docs/adr/0007-library-modules.md)): the module `inbound-http-problem` becomes the [Library module](GLOSSARY.md#structure) `lib-http`, with the same cross slice `cross.problem`; the architecture test checks that a library module has only Cross slices, no Receivers, SPIs, Handlers or Services, and no dependency on a Technology module. Breaks generated projects, so 0.14.0. With it, the generated README's "Build and run" puts each command in a block of its own, so an IDE offers one run action per command.

OpenAPI ([#4](https://github.com/svene/2026-12-06_tta/issues/4)), form errors ([#5](https://github.com/svene/2026-12-06_tta/issues/5)) and Hono in front ([#6](https://github.com/svene/2026-12-06_tta/issues/6), [svene/2026-11-29_tta-scaffolder#15](https://github.com/svene/2026-11-29_tta-scaffolder/pull/15)): the Scaffolder parts, done; their detail is in the issues.

Faster local matrix ([svene/2026-11-29_tta-scaffolder#20](https://github.com/svene/2026-11-29_tta-scaffolder/pull/20), merged 2026-12-12; CI unchanged, one job per state):

- `bin/matrix` runs a default set of 17 states: those with planted cases plus the two everything-on states (`kafka+htmx-hono+validation+openapi+playwright`, `kafka+hono-in-front+validation+openapi+playwright`); `--all` runs all 41.
- `-j N` runs N states at a time. Playwright steps take turns under a lock and run with `CI=1`; `QUARKUS_KAFKA_DEVSERVICES_SHARED=false` gives each test run its own broker. Longest states start first. A Playwright run that fails with Chromium's `ERR_NETWORK_CHANGED` (another state's Testcontainers adding or removing a Docker network) runs once more.
- Measured on 14 cores: six states 638 s with `-j 1`, 396 s with `-j 3`; the default set 718 s with `-j 3`. The CPU is the limit; the longest state (`htmx-hono`, 19 cases, about 6 min) is the floor.

Playwright without the lock ([svene/2026-11-29_tta-scaffolder#21](https://github.com/svene/2026-11-29_tta-scaffolder/pull/21), merged 2026-12-12 as 36140cf; tta docs e638eec):

- `bin/matrix -j N` runs the Playwright steps of its states one at a time, since they clash in two places. Jar mode (states without Kafka) uses the fixed ports 8089/8090; dev mode (Kafka states) uses 8080/3000 and runs `mvnw install`, which writes `org.acme:shop` to `~/.m2`. Fix: the generated `e2e-playwright/server.ts` reads its ports from the environment, defaulting to today's values, so the config that starts the app always points at it (`PlaywrightConventionsTest` and its `port-in-spec` case follow), and `bin/matrix` gives each job its own port block; plus a local Maven repo per state through `MAVEN_ARGS="-Dmaven.repo.local=<work>/m2-<state> -Dmaven.repo.local.tail=$HOME/.m2/repository"` (Maven 3.9), which needs no change to the generated projects. Expected gain: small for the default set (0–2 of about 12 min with `-j 3`; the CPU is the limit, one `./mvnw verify` keeps about four cores busy), 3–5 min for `--all` at `-j 4` and above, where the 12.5 min under the lock come near the floor.
- Done that way: `E2E_PORT` and `E2E_QUARKUS_PORT`, a port block of 20000 + 10 × slot, and a Maven repo per state under `<work>/m2/`. Measured on 14 cores: the default set 720 s with `-j 3` (718 s under the lock), `--all` 1023 s with `-j 4`.
- Considered: a container per state. It would isolate ports and files too, but Kafka needs the host's Docker socket (Dev Services start the broker), the caches must be mounted to avoid downloads, and an image (JDKs, Node, Chromium) must be kept in step with CI. It removes the lock, not the CPU limit, so it brings no more than the fix above. Worth it only if the same image locally and in CI becomes a goal of its own.
- Dropped for now: planted cases that run only the step they target (for example only the ArchitectureTest) instead of a full `./mvnw verify`. By the CI logs it saves about 10 of 24 min of planted cases, at the cost of a target in each of the 78 `expect` files, and the TypeScript cases already fail fast.

## This repo

- **Contracts beyond HTTP** ([#13](https://github.com/svene/2026-12-06_tta/issues/13)), a wayfinder map, done 2026-12-12: "AsyncAPI for the messaging Technologies, and where generated Contracts sit." Decided: one generator run per feature, the Contracts in their feature slice, and "no cross slice depends on a feature slice" without exception plus "slices are free of cycles" as general rules; Avro with a registry for channels to an external system, no schema inside the system, `parse()` on every channel; AsyncAPI not used. The map's tickets hold the detail. Write-up: [#36](https://github.com/svene/2026-12-06_tta/issues/36); Scaffolder: [svene/2026-11-29_tta-scaffolder#24](https://github.com/svene/2026-11-29_tta-scaffolder/issues/24).
- **htmx-hono navigation and version skew** ([#18](https://github.com/svene/2026-12-06_tta/issues/18)), a wayfinder map, done 2026-12-12. Decided: Quarkus answers each Page URL with the shell; htmx-hono adopts the Page table; Page URLs are spec paths (or `UiPage`); Menu entries are real links, boosted with `hx-boost:inherited="true"` by default, in both UIs; `/` redirects to the Default page; version skew is fixed at a cost (Bundle version as the bundle's content hash, stated in one header on every answer, a reload on a mismatch), which a project may also accept instead. The map's tickets hold the detail. Write-up: [#37](https://github.com/svene/2026-12-06_tta/issues/37); Scaffolder: [svene/2026-11-29_tta-scaffolder#27](https://github.com/svene/2026-11-29_tta-scaffolder/issues/27).
- **Contracts beyond HTTP, the write-up** ([#36](https://github.com/svene/2026-12-06_tta/issues/36)), done 2026-12-12: [ADR 0008](docs/adr/0008-contracts-in-their-feature-slice.md) (Contracts in their feature slice, one generator run per feature; ADR 0004 points to it); the architecture's Slices without the exception, the cycle rule and both as ArchUnit rules, a section [Code generated from an API description](docs/architecture/README.md#code-generated-from-an-api-description) and `AvroArchitectureTest`; the OpenAPI Technique and its Quarkus, view-model and JSON API pages with one execution per feature; Kafka [Schemas](docs/technologies/kafka/README.md#schemas) (external channels only, the producer owns the schema, no AsyncAPI) and [With a schema](docs/technologies/kafka/validation.md#with-a-schema-avro) (keys, headers, DLQ reasons, outbound registration, the prototype's findings, two broker-less tests).

## Source repos

Pointing them here ([#1](https://github.com/svene/2026-12-06_tta/issues/1)) and Hono 5 ([#7](https://github.com/svene/2026-12-06_tta/issues/7)):

- **svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech**: note that its general docs moved here, including `docs/architecture/virtual-threads-*.md`; the Javadoc of `AsyncEvents` points at `virtual-threads-in-this-project.md`.
  Hono 5: `inbound-http-html`'s `hono` from 4.13.12 to 5.0.1.
- **svene/2026-07-03_quarkus_triptych-architecture-demo-sm**: note that its general docs moved here.
- **svene/2026-09-03_hypermedia-quarkus-browser-hono**: note that its general docs moved here (architecture.md, development.md: htmx + Hono and end-to-end tests).
  Hono 5: `hono` from ^4.13.5 to 5.0.1 (`package.json`, both lock files); the bundle, the type check and the end-to-end tests pass.

## Other hypermedia repos

Not TTA, but orchestrated from here: the repos [svene/2026-09-05_hypermedia-htmx-umbrella-project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project) references.

- **Hono 5** ([#7](https://github.com/svene/2026-12-06_tta/issues/7)), done 2026-12-11: `hono` to 5.0.1 and lock files regenerated in each repo that uses it. Each repo's `tsconfig` needed `moduleResolution: "bundler"`, and Hono 5's Node ≥ 22.12 moved the Docker build stages from `node:20` to `node:22`.
  - The Bun servers import `serveStatic` and friends from `hono/bun`, which Hono 5 dropped; they take `@hono/bun` 1.0.1 instead: 2025-12-27_hypermedia-patterns-hono-htmx, 2025-12-31-springboot-hono-poc (`hono/`), 2026-01-24_hypermedia-dynapage-demo (`hono/`).
  - The GraalVM Polyglot repos bundle Hono's templates for GraalJS; the Hono 5 bundles run there unchanged: 2026-03-07_springboot-graalvm-jsx-poc (`hono/jsx`, `hono/jsx/dom/server`), 2026-03-09_hypermedia-springboot-graalvm-hono-demo and 2026-03-15_hypermedia-quarkus-graalvm-hono-demo (`hono/html`).
  - 2026-09-03_hypermedia-springboot-browser-hono: as its Quarkus twin under Source repos.
  - Then the umbrella project refreshes its docs with its `update-docs` skill. Its docs list only the repos that don't follow TTA; the TTA repos are covered here.
