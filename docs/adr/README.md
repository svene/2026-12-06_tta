# Decisions

Architecture decision records: hard-to-reverse, surprising trade-offs.

- [Handlers are the inbound port; there are no `*API` interfaces](0001-no-inbound-port-interfaces.md)
- [One module per direction and technology, not per feature](0002-module-per-technology.md)
- [HTTP errors are RFC 9457 problem details](0003-http-errors-are-problem-details.md)
- [Spec-first OpenAPI: generated Contracts, hand-written Wire types](0004-spec-first-openapi.md)
- [Form errors are problem details shown through the Constraint Validation API](0005-form-errors-are-problem-details.md)
- [The Hono templates may render on a Front server in front of the system](0006-hono-in-front.md)
- [Code shared by Technology modules goes into a library module of the project](0007-library-modules.md)
- [Generated Contracts sit in their feature slice, one generator run per feature](0008-contracts-in-their-feature-slice.md)
- [Server push carries signals, not content](0009-signals-not-content.md)
