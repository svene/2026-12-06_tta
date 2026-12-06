# svene/2026-11-29_tta-scaffolder @ 60e0702

| Source | Destination |
|---|---|
| templates/triptych/app-server/…/devsupport/`TriptychArchitecture`, `TriptychArchitectureConfig`, `ArchitectureTest`, `QuarkusConventionsTest`; `archunit.properties` | [Quarkus + Maven: Architecture tests](../architecture/quarkus-maven.md#architecture-tests), [Bean discovery](../architecture/quarkus-maven.md#bean-discovery) |
| templates/kafka/docs/kafka-messaging.md | [Kafka with Quarkus](../technologies/kafka/quarkus.md) (what is generated, Emitter or KafkaProducer, conventions test, with htmx-hono), [Kafka: Applying it to a new feature](../technologies/kafka/README.md#applying-it-to-a-new-feature) |
| templates/kafka/app-server/…/application.properties, `OrderMessageReceiver` | [Kafka with Quarkus: Configuration](../technologies/kafka/quarkus.md#configuration), [DLQ mechanics](../technologies/kafka/quarkus.md#the-dlq-mechanics) |
| templates/validation/inbound-http-jsonapi/`ReservationReceiver`, `cross/jsonapi/ViolationJson`; core `cross/validation/FieldViolation`; templates/triptych/…/`cross/jsonapi/BadRequest` | [HTTP JSON API with validation](../technologies/http-jsonapi/validation.md#scaffolder-an-all-text-dto-and-field-message) |

## Not yet covered

README, GLOSSARY, docs/SPEC.md, the other templates (the Kafka code beyond the above is realisation, covered by its guide): pending. The scaffolder's own workflow (flags, `./ttaw`, golden tests) stays there.
