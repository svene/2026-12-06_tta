# svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech @ 07dadee

The supermarket demo. Commit 07dadee is local and not yet pushed (origin is at b2f8493); see [FOLLOW-UPS](../../FOLLOW-UPS.md).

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
| Developer guide intro (links to validation tutorials) | pending: techniques/validation |
| Repository layout, Module map | [Quarkus + Maven: Modules](../architecture/quarkus-maven.md#modules) |
| Dependency rules | [architecture: Modules](../architecture/README.md#modules), [Rules](../architecture/README.md#rules) |
| Running tests (commands, timings, `slow` tag, continuous testing, Awaitility) | [Quarkus + Maven: Tests](../architecture/quarkus-maven.md#tests) |
| Which tests cover what | dropped: a map of the demo's test classes |
| Running the Playwright end-to-end tests | pending: techniques/e2e-testing |
| Adding a new product category | generalised: [architecture: Applying it to a new feature](../architecture/README.md#applying-it-to-a-new-feature), [Quarkus + Maven: Adding a feature](../architecture/quarkus-maven.md#adding-a-feature); the demo's product enums and `SUPPLIER_BOXES`: dropped, demo-specific |
| Adding a new adapter technology | [architecture: Applying it to a new Technology](../architecture/README.md#applying-it-to-a-new-technology), [Quarkus + Maven: Adding a Technology module](../architecture/quarkus-maven.md#adding-a-technology-module) |

## app-server/src/test/java/…/devsupport/

| Source | Destination |
|---|---|
| `TriptychArchitecture`, `TriptychArchitectureConfig` | [Quarkus + Maven: Architecture tests](../architecture/quarkus-maven.md#architecture-tests) |
| `ArchitectureTest`: scan options, `EXCLUDE_EXTERNAL_MODULES`, inbound module predicate, `inbound_adapters_do_not_use_spis` | [Quarkus + Maven: Architecture tests](../architecture/quarkus-maven.md#architecture-tests) |
| `ArchitectureTest`: `inbound_adapters_construct_domain_values_only_via_parse` | pending: techniques/validation |
| `ArchitectureTest`: `entry_points_run_on_virtual_threads`, `nothing_runs_on_platform_worker_threads`, `async_events_are_fired_only_through_async_events` | pending: techniques/virtual-threads |

## docs/architecture/

| Source | Destination |
|---|---|
| kafka-unprocessable-messages.md | [Handling unprocessable Kafka messages](../technologies/kafka/unprocessable-messages.md), copied whole; its links to validation.md repointed |
| validation.md: The decision (invalid branch by boundary) | [Kafka with validation](../technologies/kafka/validation.md#the-invalid-branch-log-and-skip); the HTTP row: [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md#the-invalid-branch-answer-400) |
| validation.md: `…_RECEIVED` / `…_PROCESSING` logging | [Kafka: Unprocessable and invalid messages](../technologies/kafka/README.md#unprocessable-and-invalid-messages) |
| validation.md: Reference example: Kafka boundary | [Kafka with validation](../technologies/kafka/validation.md), [Kafka: Unprocessable and invalid messages](../technologies/kafka/README.md#unprocessable-and-invalid-messages), [Kafka with Quarkus: DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics) (`DeadLetterOrFailStop`, `@Retry` 3 × 1 s), [Trade-offs](../technologies/kafka/README.md#trade-offs); class names `FruitDeliveryReceiver` etc. kept as an example only |
| validation.md: One channel with Avro | [Kafka with validation: With a schema](../technologies/kafka/validation.md#with-a-schema-avro); the schema file path in `external-outbound-soap`: dropped, demo layout |
| validation.md: Reference example: HTTP boundary, Verified behavior | [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md) (demo realisation, three layers, messages, tests); its admin-form paragraph: [HTTP JSON view models with validation: Demo](../technologies/http-json-vm/validation.md#demo-an-error-fragment-below-the-form), taken from the code at 07dadee: the paragraph still describes a server-rendered `orderErrors.html`, the code answers the `OrderErrors` envelope |
| validation.md: Why the `400` body is a plain array; Why not deserialize the JSON body directly into `FruitOrder` | [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md) |
| tutorial/validation-history steps 9–11 | facts in [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md); the chapters themselves: pending: techniques/validation tutorial |
| validation.md: Why the invalid-branch decision hinges on "synchronous caller?" | [Kafka with validation](../technologies/kafka/validation.md#the-invalid-branch-log-and-skip) |
| validation.md: Why an Avro schema doesn't replace `parse()` | [Kafka with validation: With a schema](../technologies/kafka/validation.md#with-a-schema-avro) |

## Not yet covered

docs/architecture/validation.md (Part 1 and 2 except the Kafka parts below), virtual-threads-*.md, docs/tutorial/validation-history/, docs/tutorial/validation-new-feature/, e2e-playwright/: pending, with their Technologies and Techniques.

Out of scope, demo-specific: docs/architecture/architecture-flow*.md, architecture-module-participants.md, flows/, split-inventory_wip, two-pods_wip, live-updates_wip, wip_validation, browser-templating_wip, docs/ai/, PLAN.md.
