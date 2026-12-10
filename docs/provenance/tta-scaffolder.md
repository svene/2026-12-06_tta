# svene/2026-11-29_tta-scaffolder @ 60e0702

| Source | Destination |
|---|---|
| templates/triptych/app-server/…/devsupport/`TriptychArchitecture`, `TriptychArchitectureConfig`, `ArchitectureTest`, `QuarkusConventionsTest`; `archunit.properties` | [Quarkus + Maven: Architecture tests](../architecture/quarkus-maven.md#architecture-tests), [Bean discovery](../architecture/quarkus-maven.md#bean-discovery) |
| templates/kafka/docs/kafka-messaging.md | [Kafka with Quarkus](../technologies/kafka/quarkus.md) (what is generated, Emitter or KafkaProducer, conventions test, with htmx-hono), [Kafka: Applying it to a new feature](../technologies/kafka/README.md#applying-it-to-a-new-feature) |
| templates/kafka/app-server/…/application.properties, `OrderMessageReceiver` | [Kafka with Quarkus: Configuration](../technologies/kafka/quarkus.md#configuration), [DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics) |
| templates/validation/inbound-http-jsonapi/`ReservationReceiver`, `cross/jsonapi/ViolationJson`; core `cross/validation/FieldViolation`; templates/triptych/…/`cross/jsonapi/BadRequest` | [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md#text-wire-type-the-scaffolders-and-problem-details) |
| templates/htmx-hono/inbound-http-json-vm/…/`UiResponse`, `UiRoute`, `UiRouteSource`, `UiRouteCatalog`, `UiRouteReceiver`, `HtmxHeaders`, `UiRouteName`, `UiEventName` | [with Quarkus: The envelope and the route table](../technologies/http-json-vm/quarkus.md#the-envelope-and-the-route-table) |
| templates/htmx-hono/…/`ReservationUiReceiver`, `ReservationActionReceiver`, the `*VM` records (reservation and order) | [with Quarkus](../technologies/http-json-vm/quarkus.md) (route table, [Actions](../technologies/http-json-vm/quarkus.md#actions)), [Applying it to a new feature](../technologies/http-json-vm/README.md#applying-it-to-a-new-feature) |
| templates/htmx-hono/inbound-http-json-vm/pom.xml, `api.ts`, `api-client.ts`, `route-types.ts`, `route-helpers.ts`, `routes.ts`, package.json, tsconfig.json | [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript), [Node in the Maven build](../technologies/http-json-vm/quarkus.md#node-in-the-maven-build); the TS beyond the generated names: [htmx + Hono with Quarkus: Where the files are](../techniques/htmx-hono/quarkus.md#where-the-files-are), [The bundle](../techniques/htmx-hono/quarkus.md#the-bundle) |
| templates/htmx-hono/…/`index.html` | [with Quarkus: The static shell](../technologies/http-json-vm/quarkus.md#the-static-shell) |
| templates/htmx-hono/…/`OrderUiReceiver`, `OrderActionReceiver`, `OrderEventReceiver`, `UiEventsSSE`, `ui-events.js` | [Kafka with Quarkus](../technologies/kafka/quarkus.md) (the SSE follow-up), [Rules: Actions](../technologies/http-json-vm/README.md#actions) |
| templates/htmx-hono/…/`ReservationUiTest`, `OrderUiTest`, `UiRouteReceiverUnitTest`, `HtmxHonoConventionsTest` | [Testing](../technologies/http-json-vm/README.md#testing), [What enforces them](../technologies/http-json-vm/README.md#what-enforces-them), [with Quarkus: Testing](../technologies/http-json-vm/quarkus.md#testing) |
| templates/htmx-hono/…/`hx-hono.ts`, `render.ts`, `main.ts`, the `*.ts` templates, `DevReloadSSE`, `JsBundleWatcher`, `dev-reload.js`, vendored htmx and Bulma | [htmx + Hono](../techniques/htmx-hono/README.md) (What it is, Rules), [with Quarkus](../techniques/htmx-hono/quarkus.md) (Where the files are, Dev reload) |
| templates/validation/inbound-http-json-vm/`ReservationActionReceiver`, `OrderActionReceiver`, `FormErrors` | [HTTP JSON view models with validation](../technologies/http-json-vm/validation.md#how-it-got-here) (superseded by [ADR 0005](../adr/0005-form-errors-are-problem-details.md): `FormErrors` goes) |
| core `cross/validation/ConstructorValidation`, `FieldViolation`; `Reservation`, `ParsedReservation`, `ReservationTest`; `Order`, `ParsedOrder`, `OrderTest` | [Validation with Quarkus](../techniques/validation/quarkus.md) (The shared plumbing, The domain value, Testing) |
| templates/validation/…/devsupport/`ValidationArchitectureTest`, `ValidationConventionsTest` | [Validation with Quarkus: Enforcement](../techniques/validation/quarkus.md#enforcement) |
| templates/kafka (with validation)/`OrderMessage`, `OrderMessageReceiver`, `UnprocessableMessageException`, `OrderMessageReceiverTest` | [Kafka with validation](../technologies/kafka/validation.md), [Kafka with Quarkus: DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics) |
| templates/playwright/e2e-playwright/`server.ts`, `playwright.config.ts`, `global-setup.ts`, package.json, tsconfig.json, .gitignore, `reservation.spec.ts`, `order.spec.ts` | [End-to-end testing with Quarkus](../techniques/e2e-testing/quarkus.md) (The files, The two modes, The config, The dev-mode warm-up), [End-to-end testing: Rules](../techniques/e2e-testing/README.md#rules) |
| templates/playwright/…/devsupport/`PlaywrightConventionsTest`; the README's `## Architecture` link | [End-to-end testing with Quarkus: Enforcement](../techniques/e2e-testing/quarkus.md#enforcement), [The tta Scaffolder](../techniques/e2e-testing/quarkus.md#the-tta-scaffolder) |

## Docs

| Source | Destination |
|---|---|
| README: intro (what the Scaffolder makes) | [README: Where it comes from](../../README.md#where-it-comes-from), [glossary: tta Scaffolder](../../GLOSSARY.md#tooling) |
| README: Background (demos → skills → Scaffolder, the Setup guide retired) and References | [README: Where it comes from](../../README.md#where-it-comes-from) |
| README: Usage; CONTRIBUTING.md | dropped: the Scaffolder's own workflow (flags, `./ttaw`, conflicts, releases) |
| GLOSSARY.md: TTA | [glossary: TTA](../../GLOSSARY.md#the-architecture) |
| GLOSSARY.md: Scaffolder, Choices, Choices file | Scaffolder: [glossary: tta Scaffolder](../../GLOSSARY.md#tooling); the rest dropped: the Scaffolder's own workflow |
| docs/SPEC.md §5 Templates (overlay layers, one per step) | dropped: how the Scaffolder stores the code; that the Scaffolder holds the only copy: [glossary: tta Scaffolder](../../GLOSSARY.md#tooling) |
| docs/SPEC.md §10 The skills (who does what) | [glossary: Technique skill](../../GLOSSARY.md#tooling), [README: Where it comes from](../../README.md#where-it-comes-from) |
| docs/SPEC.md §1–4, 6–9 (stack, choices, prompts, generation, versions, testing, choices file, CLI) | dropped: the Scaffolder's own workflow |
| the other templates (`bare`, the Kafka code beyond the rows above) | dropped: realisation, covered by the Technology pages linked above |
