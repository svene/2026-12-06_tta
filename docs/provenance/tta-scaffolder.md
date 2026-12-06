# svene/2026-11-29_tta-scaffolder @ 60e0702

| Source | Destination |
|---|---|
| templates/triptych/app-server/…/devsupport/`TriptychArchitecture`, `TriptychArchitectureConfig`, `ArchitectureTest`, `QuarkusConventionsTest`; `archunit.properties` | [Quarkus + Maven: Architecture tests](../architecture/quarkus-maven.md#architecture-tests), [Bean discovery](../architecture/quarkus-maven.md#bean-discovery) |
| templates/kafka/docs/kafka-messaging.md | [Kafka with Quarkus](../technologies/kafka/quarkus.md) (what is generated, Emitter or KafkaProducer, conventions test, with htmx-hono), [Kafka: Applying it to a new feature](../technologies/kafka/README.md#applying-it-to-a-new-feature) |
| templates/kafka/app-server/…/application.properties, `OrderMessageReceiver` | [Kafka with Quarkus: Configuration](../technologies/kafka/quarkus.md#configuration), [DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics) |
| templates/validation/inbound-http-jsonapi/`ReservationReceiver`, `cross/jsonapi/ViolationJson`; core `cross/validation/FieldViolation`; templates/triptych/…/`cross/jsonapi/BadRequest` | [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md#scaffolder-an-all-text-dto-and-field-message) |
| templates/htmx-hono/inbound-http-json-vm/…/`UiResponse`, `UiRoute`, `UiRouteSource`, `UiRouteCatalog`, `UiRouteReceiver`, `HtmxHeaders`, `UiRouteName`, `UiEventName` | [with Quarkus: The envelope and the route table](../technologies/http-json-vm/quarkus.md#the-envelope-and-the-route-table) |
| templates/htmx-hono/…/`ReservationUiReceiver`, `ReservationActionReceiver`, the `*VM` records (reservation and order) | [with Quarkus](../technologies/http-json-vm/quarkus.md) (route table, [Actions](../technologies/http-json-vm/quarkus.md#actions)), [Applying it to a new feature](../technologies/http-json-vm/README.md#applying-it-to-a-new-feature) |
| templates/htmx-hono/inbound-http-json-vm/pom.xml, `api.ts`, `api-client.ts`, `route-types.ts`, `route-helpers.ts`, `routes.ts`, package.json, tsconfig.json | [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript), [Node in the Maven build](../technologies/http-json-vm/quarkus.md#node-in-the-maven-build); the TS beyond the generated names: pending: techniques/htmx-hono |
| templates/htmx-hono/…/`index.html` | [with Quarkus: The static shell](../technologies/http-json-vm/quarkus.md#the-static-shell) |
| templates/htmx-hono/…/`OrderUiReceiver`, `OrderActionReceiver`, `OrderEventReceiver`, `UiEventsSSE`, `ui-events.js` | [Kafka with Quarkus](../technologies/kafka/quarkus.md) (the SSE follow-up), [Rules: Actions](../technologies/http-json-vm/README.md#actions) |
| templates/htmx-hono/…/`ReservationUiTest`, `OrderUiTest`, `UiRouteReceiverUnitTest`, `HtmxHonoConventionsTest` | [Testing](../technologies/http-json-vm/README.md#testing), [What enforces them](../technologies/http-json-vm/README.md#what-enforces-them), [with Quarkus: Testing](../technologies/http-json-vm/quarkus.md#testing) |
| templates/htmx-hono/…/`hx-hono.ts`, `render.ts`, `main.ts`, the `*.ts` templates, `DevReloadSSE`, `JsBundleWatcher`, `dev-reload.js`, vendored htmx and Bulma | pending: techniques/htmx-hono |
| templates/validation/inbound-http-json-vm/`ReservationActionReceiver`, `OrderActionReceiver`, `FormErrors` | [HTTP JSON view models with validation](../technologies/http-json-vm/validation.md#scaffolder-the-form-again-with-its-errors) |
| core `cross/validation/ConstructorValidation`, `FieldViolation`; `Reservation`, `ParsedReservation`, `ReservationTest`; `Order`, `ParsedOrder`, `OrderTest` | [Validation with Quarkus](../techniques/validation/quarkus.md) (The shared plumbing, The domain value, Testing) |
| templates/validation/…/devsupport/`ValidationArchitectureTest`, `ValidationConventionsTest` | [Validation with Quarkus: Enforcement](../techniques/validation/quarkus.md#enforcement) |
| templates/kafka (with validation)/`OrderMessage`, `OrderMessageReceiver`, `UnprocessableMessageException`, `OrderMessageReceiverTest` | [Kafka with validation](../technologies/kafka/validation.md), [Kafka with Quarkus: DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics) |

## Not yet covered

README, GLOSSARY, docs/SPEC.md, the other templates (the Kafka code beyond the above is realisation, covered by its guide): pending. The scaffolder's own workflow (flags, `./ttaw`, golden tests) stays there.
