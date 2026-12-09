# Technologies

A [Technology](../../GLOSSARY.md#the-architecture) is a wire the system talks over. It brings one or more [Technology modules](../../GLOSSARY.md#structure). Each one has a concept page (`README.md`), and where they exist, a page on how Quarkus and Maven realise it (`quarkus.md`) one on [validation](../techniques/validation/README.md) at its boundary (`validation.md`), and one on [OpenAPI](../techniques/openapi/README.md) (`openapi.md`).

| Technology | Modules |
|---|---|
| [HTTP with a JSON API](http-jsonapi/README.md) | `inbound-http-jsonapi` |
| [HTTP with JSON view models](http-json-vm/README.md) | `inbound-http-json-vm` |
| [Kafka](kafka/README.md) | `inbound-kafka`, `outbound-kafka` |

The [Techniques](../techniques/README.md) are the ways of building that fit into TTA.
