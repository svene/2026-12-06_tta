# svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech @ 07dadee

The supermarket demo.

## concepts.md

| Section | Destination |
|---|---|
| Concepts / Aspects | [architecture](../architecture/README.md#modules) |
| Pros, Cons, Recommendation | [architecture: Modules](../architecture/README.md#modules), [ADR 0002](../adr/0002-module-per-technology.md) |
| Other remarks (Triptych naming, no `*API`) | [coming from hexagonal](../architecture/coming-from-hexagonal.md) |
| Goal | architecture intro; "the supermarket domain is kept simple": dropped, demo framing |
| Hexagonal architecture in one paragraph | [architecture: The three panels](../architecture/README.md#the-three-panels) |
| Naming conventions | [architecture: Roles](../architecture/README.md#roles); demo class names dropped, demo-specific |
| Why inbound ports have no interface | [ADR 0001](../adr/0001-no-inbound-port-interfaces.md), [architecture: Roles](../architecture/README.md#roles), [Quarkus + Maven: Tests](../architecture/quarkus-maven.md#tests) (`@InjectMock` on classes) |
| Module-per-technology, not module-per-domain | [ADR 0002](../adr/0002-module-per-technology.md), [architecture: Modules](../architecture/README.md#modules) |
| The core module | [Quarkus + Maven: Modules](../architecture/quarkus-maven.md#modules) |
| External system stubs | [architecture: External surrogates](../architecture/README.md#external-surrogates), [Quarkus + Maven](../architecture/quarkus-maven.md#modules) (shared broker via Dev Services) |
| Kafka channel naming: the `-out` suffix | [Kafka: Channels and topics](../technologies/kafka/README.md#channels-and-topics) |
| Kafka-based supplier vs. REST/SOAP suppliers | [architecture: Synchronous and asynchronous SPIs](../architecture/README.md#synchronous-and-asynchronous-spis-look-the-same); the non-food flow itself dropped, demo-specific |
| Audit log and the single-responsibility rule | [architecture: Who may call whom](../architecture/README.md#who-may-call-whom) |
| Customer checkout: external stub → Kafka → inbound adapter | Receiver role and surrogate role: architecture. Keying by cart id for order, idempotent picks and checkouts: [Kafka: Channels and topics](../technologies/kafka/README.md#channels-and-topics). Cart reservation, store simulation, cart expiry: dropped, demo domain |
| Store occupancy: a snapshot topic, tills behind an outbound port | keyed snapshot topic, idempotent upsert and history key, log compaction, rates from the source's report: [Kafka: Channels and topics](../technologies/kafka/README.md#channels-and-topics). A command to an external system through an SPI: covered by [Roles](../architecture/README.md#roles). Till policy, charts, flow metrics: dropped, demo domain |
| One inbound port, multiple adapters | [architecture: One Handler, many Receivers](../architecture/README.md#one-handler-many-receivers) |
| External stub modules: technology-per-module, product-type-per-package | [architecture: External surrogates](../architecture/README.md#external-surrogates), [Quarkus + Maven: Modules](../architecture/quarkus-maven.md#modules) |
| HTML interface vs. JSON API | thin Receivers: [architecture](../architecture/README.md#roles); JSON API for tests and as integration point: [architecture: Testing](../architecture/README.md#testing); `{route, vm}` rendering: [HTTP with JSON view models](../technologies/http-json-vm/README.md), the demo's `UiResponse` factories: [with Quarkus](../technologies/http-json-vm/quarkus.md#the-hono-repos-variant). The `/admin` and `/shop` page contents: dropped, demo-specific |
| What this POC does not show | dropped: describes the demo's scope, not TTA |

## README.md

| Section | Destination |
|---|---|
| Usage (prerequisites, start, browser, JSON API, admin, shop, styling and live updates) | dropped: running the demo |
| Developer guide intro (links to validation tutorials) | [validation](../techniques/validation/README.md), its [tutorial](../techniques/validation/tutorial/README.md) and [new-feature guide](../techniques/validation/new-feature.md) |
| Repository layout, Module map | [Quarkus + Maven: Modules](../architecture/quarkus-maven.md#modules) |
| Dependency rules | [architecture: Modules](../architecture/README.md#modules), [Rules](../architecture/README.md#rules) |
| Running tests (commands, timings, `slow` tag, continuous testing, Awaitility) | [Quarkus + Maven: Tests](../architecture/quarkus-maven.md#tests) |
| Which tests cover what | dropped: a map of the demo's test classes |
| Running the Playwright end-to-end tests | [End-to-end testing with Quarkus: The files](../techniques/e2e-testing/quarkus.md#the-files) (`npm ci`, install, `npm test`; Docker or Podman for Dev Services) |
| Adding a new product category | generalised: [architecture: Applying it to a new feature](../architecture/README.md#applying-it-to-a-new-feature), [Quarkus + Maven: Adding a feature](../architecture/quarkus-maven.md#adding-a-feature); the demo's product enums and `SUPPLIER_BOXES`: dropped, demo-specific |
| Adding a new adapter technology | [architecture: Applying it to a new Technology](../architecture/README.md#applying-it-to-a-new-technology), [Quarkus + Maven: Adding a Technology module](../architecture/quarkus-maven.md#adding-a-technology-module) |

## app-server/src/test/java/…/devsupport/

| Source | Destination |
|---|---|
| `TriptychArchitecture`, `TriptychArchitectureConfig` | [Quarkus + Maven: Architecture tests](../architecture/quarkus-maven.md#architecture-tests) |
| `ArchitectureTest`: scan options, `EXCLUDE_EXTERNAL_MODULES`, inbound module predicate, `inbound_adapters_do_not_use_spis` | [Quarkus + Maven: Architecture tests](../architecture/quarkus-maven.md#architecture-tests) |
| `ArchitectureTest`: `inbound_adapters_construct_domain_values_only_via_parse` | [Validation with Quarkus: `ValidationArchitectureTest`](../techniques/validation/quarkus.md#validationarchitecturetest) (the demo variant), [Enforcement](../techniques/validation/README.md#enforcement) |
| `ArchitectureTest`: `entry_points_run_on_virtual_threads`, `nothing_runs_on_platform_worker_threads`, `async_events_are_fired_only_through_async_events` | [Virtual threads with Quarkus: Enforcement](../techniques/virtual-threads/quarkus.md#enforcement), [What enforces them](../techniques/virtual-threads/README.md#what-enforces-them) |

## docs/architecture/

| Source | Destination |
|---|---|
| kafka-unprocessable-messages.md | [Handling unprocessable Kafka messages](../technologies/kafka/unprocessable-messages.md), copied whole; its links to validation.md repointed |
| validation.md: The decision (invalid branch by boundary) | [Kafka with validation](../technologies/kafka/validation.md#the-invalid-branch-log-and-skip); the HTTP row: [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md#the-invalid-branch-answer-400) |
| validation.md: `…_RECEIVED` / `…_PROCESSING` logging | [Kafka: Unprocessable and invalid messages](../technologies/kafka/README.md#unprocessable-and-invalid-messages) |
| validation.md: Reference example: Kafka boundary | [Kafka with validation](../technologies/kafka/validation.md), [Kafka: Unprocessable and invalid messages](../technologies/kafka/README.md#unprocessable-and-invalid-messages), [Kafka with Quarkus: DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics) (`DeadLetterOrFailStop`, `@Retry` 3 × 1 s), [Trade-offs](../technologies/kafka/README.md#trade-offs); class names `FruitDeliveryReceiver` etc. kept as an example only |
| validation.md: One channel with Avro | [Kafka with validation: With a schema](../technologies/kafka/validation.md#with-a-schema-avro); the schema file path in `external-outbound-soap`: dropped, demo layout |
| validation.md: Reference example: HTTP boundary, Verified behavior | [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md) (demo realisation, three layers, messages, tests); its admin-form paragraph: [HTTP JSON view models with validation: Demo](../technologies/http-json-vm/validation.md#how-it-got-here) (superseded by [ADR 0005](../adr/0005-form-errors-are-problem-details.md)), taken from the code at 07dadee: the paragraph still describes a server-rendered `orderErrors.html`, the code answers the `OrderErrors` envelope |
| validation.md: Why the `400` body is a plain array; Why not deserialize the JSON body directly into `FruitOrder` | [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md) |
| tutorial/validation-history steps 9–11 | facts in [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md); the steps: [tutorial 9–11](../techniques/validation/tutorial/09-http-declarative-valid.md). Step 11's detour (`String` fields, rejected because "a JSON number should be a JSON number" and clients would send `"5"`) is no longer a rejection: the Text wire type keeps the contract typed, and the fact is kept as a consideration in [Typed or text wire type](../techniques/validation/README.md#typed-or-text-wire-type) (both accept `"5"`) and in tutorial 11's "Choosing". From step 11 on, the tutorial's JSON Receivers use a Text wire type, unlike the demo's code; the demo's Typed wire type is kept as step 11's alternative |
| validation.md: Why the invalid-branch decision hinges on "synchronous caller?" | [Kafka with validation](../technologies/kafka/validation.md#the-invalid-branch-log-and-skip), [Each boundary decides the invalid branch](../techniques/validation/README.md#each-boundary-decides-the-invalid-branch) |
| validation.md: Why an Avro schema doesn't replace `parse()` | [Kafka with validation: With a schema](../technologies/kafka/validation.md#with-a-schema-avro) |
| validation.md: intro, Part 1/Part 2 framing | [validation](../techniques/validation/README.md) intro; the link to `wip_validation.md` (rollout status): dropped, demo-specific |
| validation.md: The shared building block | [The domain value and `parse()`](../techniques/validation/README.md#the-domain-value-and-parse), [Text input](../techniques/validation/README.md#text-input), [Validation with Quarkus: The domain value](../techniques/validation/quarkus.md#the-domain-value) |
| validation.md: `FruitsHandler`: the same construction guarantee | [Handlers and SPIs take domain values](../techniques/validation/README.md#handlers-and-spis-take-domain-values); its admin-form paragraph: [HTTP JSON view models with validation: Demo](../technologies/http-json-vm/validation.md#how-it-got-here) (superseded by [ADR 0005](../adr/0005-form-errors-are-problem-details.md)); `FruitSupplierService` and the REST client's `OrderRequest`: dropped, demo names |
| validation.md: Multi-item input: `Purchase`; After parsing: stock is a business rule | [Lists](../techniques/validation/README.md#lists), [Business rules are not validation](../techniques/validation/README.md#business-rules-are-not-validation), [tutorial 13–14](../techniques/validation/tutorial/13-multi-item-purchase.md) |
| validation.md: Constructor vs. `parse()` | [The domain value and `parse()`](../techniques/validation/README.md#the-domain-value-and-parse), [Enforcement](../techniques/validation/README.md#enforcement), [Trade-offs](../techniques/validation/README.md#trade-offs), [tutorial 6](../techniques/validation/tutorial/06-enforcing-parse.md) |
| validation.md: Where `quarkus-hibernate-validator` is declared; Why per-module | [Validation with Quarkus: Build](../techniques/validation/quarkus.md#build) |
| validation.md: Why no `Valid` wrapper; Known trade-off: `Xxx implements ParsedXxx` | [Trade-offs](../techniques/validation/README.md#trade-offs), [tutorial 4](../techniques/validation/tutorial/04-sealed-parse-result.md); the pointer to `wip_validation.md`: dropped, demo-specific |
| validation.md: Why `validateConstructorParameters`; Why a never-invoked second constructor; Why `ParsedXxx` is a separate file | [tutorial 4–5](../techniques/validation/tutorial/05-bean-validation.md), [Text input](../techniques/validation/README.md#text-input), [Trade-offs](../techniques/validation/README.md#trade-offs), [Validation with Quarkus: The domain value](../techniques/validation/quarkus.md#the-domain-value) |
| validation.md: Why not Quarkus's declarative `@Valid` | [Trade-offs](../techniques/validation/README.md#trade-offs), [tutorial 5 and 9](../techniques/validation/tutorial/09-http-declarative-valid.md) |
| validation.md: References | Quarkus validation guide and discussion #32275: [Validation with Quarkus: Sources](../techniques/validation/quarkus.md#sources); the Avro and Apicurio guides: [Kafka with validation: Sources](../technologies/kafka/validation.md#sources) |
| tutorial/validation-history steps 1–8, 12–17, README | [tutorial](../techniques/validation/tutorial/README.md), one file per step of the same name, ported whole (code included) with TTA vocabulary and links to this repo; the rejected alternatives also in [Rejected alternatives](../techniques/validation/README.md#rejected-alternatives) |
| tutorial/validation-new-feature sections 1–5, Checklist | [new-feature guide](../techniques/validation/new-feature.md); the code also in [Validation with Quarkus](../techniques/validation/quarkus.md). The last checklist item ("validation.md updated if the feature adds a new kind of input") reworded to [A new boundary](../techniques/validation/README.md#a-new-boundary). Mongo audit log as the receipt log: kept as the demo's variant of `<OP>_RECEIVED` |
| virtual-threads-vs-mutiny.md: The short version | [Virtual threads](../techniques/virtual-threads/README.md) intro, [Rules](../techniques/virtual-threads/README.md#rules); the incremental move: [Migrating from Mutiny](../techniques/virtual-threads/migrating-from-mutiny.md) |
| virtual-threads-vs-mutiny.md: Two problems that Mutiny solves, Analogy for frontend developers | [Virtual threads: What it is](../techniques/virtual-threads/README.md#what-it-is), code included |
| virtual-threads-vs-mutiny.md: How Quarkus decides which thread runs your code | [Virtual threads with Quarkus: How Quarkus decides the thread](../techniques/virtual-threads/quarkus.md#how-quarkus-decides-the-thread) |
| virtual-threads-vs-mutiny.md: What gets simpler | [Virtual threads: Trade-offs](../techniques/virtual-threads/README.md#trade-offs) |
| virtual-threads-vs-mutiny.md: What stays Mutiny | [Rules](../techniques/virtual-threads/README.md#rules) 3 and the table |
| virtual-threads-vs-mutiny.md: Fan-out/fan-in (Status, assumptions, examples 1–4, what gets better, what doesn't come free, Java 25, two options) | [Fan-out with structured concurrency](../techniques/virtual-threads/structured-concurrency.md), copied whole |
| virtual-threads-vs-mutiny.md: Decision guide | [Rules](../techniques/virtual-threads/README.md#rules), the table, technology-neutral; `@RunOnVirtualThread` / `@Blocking`: [with Quarkus](../techniques/virtual-threads/quarkus.md) |
| virtual-threads-vs-mutiny.md: Sources | [Virtual threads: Sources](../techniques/virtual-threads/README.md#sources), [Fan-out: Sources](../techniques/virtual-threads/structured-concurrency.md#sources) |
| virtual-threads-migrating-from-mutiny.md | [Migrating from Mutiny](../techniques/virtual-threads/migrating-from-mutiny.md), copied whole; its pitfalls also in [Trade-offs](../techniques/virtual-threads/README.md#trade-offs) and [Testing](../techniques/virtual-threads/README.md#testing) |
| virtual-threads-in-this-project.md: Starting point | [Virtual threads: How it got here](../techniques/virtual-threads/README.md#how-it-got-here) |
| virtual-threads-in-this-project.md: What runs where | [Virtual threads with Quarkus: What runs where](../techniques/virtual-threads/quarkus.md#what-runs-where), generalised per kind of entry point; the class-by-class table stays in the demo (linked @0dd2054) |
| virtual-threads-in-this-project.md: Decisions (Kafka, async events) | [Rules: Kafka](../techniques/virtual-threads/README.md#kafka-one-message-at-a-time), [Rules: Async events](../techniques/virtual-threads/README.md#async-events-on-the-executor-not-per-observer); the code: [with Quarkus: Kafka](../techniques/virtual-threads/quarkus.md#kafka), [Async events](../techniques/virtual-threads/quarkus.md#async-events) |
| virtual-threads-in-this-project.md: Guards | [with Quarkus: Enforcement](../techniques/virtual-threads/quarkus.md#enforcement), [Testing](../techniques/virtual-threads/quarkus.md#testing), [The pinning check](../techniques/virtual-threads/quarkus.md#the-pinning-check) |
| virtual-threads-in-this-project.md: Limits | [with Quarkus: Versions and limits](../techniques/virtual-threads/quarkus.md#versions-and-limits) |
| virtual-threads-in-this-project.md: "tracked in PLAN.md" | dropped: PLAN.md is out of scope; its history is summarised in [How it got here](../techniques/virtual-threads/README.md#how-it-got-here) |

## Virtual-thread code

| Source | Destination |
|---|---|
| core `cross/events/AsyncEvents`, `EventExecutor`; inbound-event `EventExecutorProducer` | [Virtual threads with Quarkus: Async events](../techniques/virtual-threads/quarkus.md#async-events) |
| inbound-event `DcSeedReceiver.onStart` | [Virtual threads with Quarkus: Startup work](../techniques/virtual-threads/quarkus.md#startup-work) |
| app-server `application.properties`: `smallrye.messaging.worker.<virtual-thread>.max-concurrency=1` and its comment | [Virtual threads with Quarkus: Kafka](../techniques/virtual-threads/quarkus.md#kafka) |
| app-server tests `AsyncEventsTest`, `TestEventThreadRecorder`; `KafkaTransientFailureTest.messages_are_processed_one_at_a_time_in_order` | [Virtual threads with Quarkus: Testing](../techniques/virtual-threads/quarkus.md#testing) |

## e2e-playwright/

| Source | Destination |
|---|---|
| `playwright.config.ts` (build before `quarkus:dev`, console and analytics flags, `reuseExistingServer: !CI`, the `-D` flags with their comments, `retries: 0`, `actionTimeout`, timeout above the polls) | [End-to-end testing with Quarkus: The config](../techniques/e2e-testing/quarkus.md#the-config), [End-to-end testing: Rules](../techniques/e2e-testing/README.md#rules) (4–6, 9), [How it got here](../techniques/e2e-testing/README.md#how-it-got-here) |
| `global-setup.ts` | [End-to-end testing with Quarkus: The dev-mode warm-up](../techniques/e2e-testing/quarkus.md#the-dev-mode-warm-up) |
| `package.json` (`^` ranges) | [How it got here](../techniques/e2e-testing/README.md#how-it-got-here) (pinned exactly instead) |
| tests: `RUN_ID`, `expect.poll` for Kafka-driven updates, the reset answered by `page.route` | [Rules](../techniques/e2e-testing/README.md#rules) 9–11; the specs themselves (admin, audit-log, location, shop): dropped: demo-specific pages |

## Not yet covered

Out of scope, demo-specific: docs/architecture/architecture-flow*.md, architecture-module-participants.md, flows/, split-inventory_wip, two-pods_wip, live-updates_wip, wip_validation, browser-templating_wip, docs/ai/, PLAN.md.
