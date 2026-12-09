# Coming from hexagonal architecture

TTA keeps the structure of hexagonal architecture (ports and adapters) and renames its parts by role. One port disappears.

| Hexagonal / ports and adapters | TTA | Change |
|---|---|---|
| primary (driving) adapter | `*Receiver` | renamed |
| primary (inbound) port, `*Port` interface | none: the Handler's public methods | dropped ([ADR 0001](../adr/0001-no-inbound-port-interfaces.md)) |
| use case / application service | `*Handler` | unchanged |
| secondary (driven) port, `*Port` interface | `*SPI` | renamed |
| secondary adapter | `*Service` | unchanged |

An earlier stage of TTA named the inbound port `*API`, which made the set API, SPI, Receiver and Service. The `*API` interfaces each had exactly one implementation and inverted no dependency, so they were dropped. A `*API` or `*Port` interface in a TTA project is a leftover to remove. The name API stays, at the system's edge: it means the wire contracts the Receivers serve ([Receivers are the API of the system](README.md#receivers-are-the-api-of-the-system)).

The [single-module naming demo](https://github.com/svene/2026-07-03_quarkus_triptych-architecture-demo-sm) shows the renaming on a minimal Quarkus app, at the `*API` stage. It is meant to illustrate the names, not as a template.

## Further reading

- Herberto Graça, [Explicit Architecture: DDD, Hexagonal, Onion, Clean, CQRS, … how I put it all together](https://herbertograca.com/2017/11/16/explicit-architecture-01-ddd-hexagonal-onion-clean-cqrs-how-i-put-it-all-together/)
