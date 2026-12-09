# Handlers are the inbound port; there are no `*API` interfaces

Classic hexagonal architecture, and the first Triptych demo, give each inbound port an interface (`*API`) that the Handler implements. We dropped them. A Receiver depends on the core whether it injects an interface or the Handler, so the interface inverts no dependency. Every `*API` had exactly one implementation. Tests drive a Receiver against the real Handler. The interfaces were ceremony without variation. The rule that replaces them: a Handler's public methods are exactly its inbound port, and everything else is private. Outbound ports (SPIs) stay interfaces, because they do invert the dependency.

## Consequences

The module graph cannot stop a Receiver from bypassing a Handler by injecting an SPI, since SPIs live in the core and every inbound module depends on the core. An architecture test enforces that rule instead.

The name API moved from the core to where callers meet the system: it now means the wire contracts the Receivers serve ([Receivers are the API of the system](../architecture/README.md#receivers-are-the-api-of-the-system)).
