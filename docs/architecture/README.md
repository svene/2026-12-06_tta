# The Triptych architecture

The Triptych architecture (TTA) is a variant of hexagonal architecture. It draws a system as three panels and names each part by its role. This page defines it without assuming any language or framework. [Quarkus + Maven](quarkus-maven.md) shows the reference realisation, and [Coming from hexagonal](coming-from-hexagonal.md) maps the classic names onto TTA's.

## The three panels

```mermaid
flowchart LR
    subgraph inbound["Inbound adapters"]
        R1[Receiver<br/>HTTP]
        R2[Receiver<br/>Kafka]
    end
    subgraph core["Core"]
        H[Handler]
        D[(domain)]
        S1[[SPI]]
        H --> D
        H --> S1
    end
    subgraph outbound["Outbound adapters"]
        V1[Service<br/>Postgres]
        V2[Service<br/>REST client]
    end
    R1 --> H
    R2 --> H
    V1 -. implements .-> S1
    V2 -. implements .-> S1
```

- **Core** (the middle panel) holds the domain model, the use cases and the contracts the use cases need from outside. It depends on no adapter, so it does not depend on any infrastructure choice and can be tested without a container.
- **Inbound adapters** (left) turn an outside event, such as an HTTP request, a message or a timer tick, into a call on a use case.
- **Outbound adapters** (right) implement the core's contracts with one concrete technology, such as a database, a broker or a remote API.

The core never refers to an adapter. Adapters know the core, but they never know each other.

## Roles

A class's role is given by its name suffix, and the role fixes which panel the class belongs to.

| Role | Panel | What it is |
|---|---|---|
| **Handler** | core | A use case. Its public methods are exactly the inbound port; everything else is private. |
| **SPI** | core | An outbound port: a public interface for something the core needs from outside. |
| **Receiver** | inbound | An inbound adapter. It translates an outside event into a call on a Handler. |
| **Service** | outbound | An outbound adapter. It implements one SPI with one technology. |

There is no inbound-port interface. An outbound port earns its interface because it inverts the dependency: the core calls a database without depending on it. An inbound port inverts nothing, because a Receiver depends on the core either way. So a Receiver calls the Handler directly ([ADR 0001](../adr/0001-no-inbound-port-interfaces.md)).

### Who may call whom

- A Receiver calls a Handler. It never touches an SPI: going straight to an SPI would bypass the use case, and with it the decisions the use case makes.
- A Handler calls the domain, SPIs and cross-slice code. It may call a Handler in a cross slice, never one in a feature slice (see [Slices](#slices)).
- A Service implements an SPI and may use the domain types that the SPI's signature names.

Decisions that must be recorded belong in the core. An audit log, for example, is written only by Handlers: a Receiver calls a Handler method and the Handler logs inside its own boundary. The audit trail then shows what the application decided to do, not the raw events it received.

### One Handler, many Receivers

A single Handler can be driven by several Receivers, each over a different Technology, without any change to the core. In the supermarket demo one purchase use case is reached from three channels:

| Receiver | Technology | Caller |
|---|---|---|
| a cashpoint Receiver | Kafka | the checkout systems of the physical stores |
| a shop Receiver | HTTP with HTML | customers buying in the browser |
| a product API Receiver | HTTP with a JSON API | scripts, tests and other frontends |

The core does not know how a purchase arrived. A fourth channel, such as a voice assistant, is one more Receiver and no change to the Handler. The core defines *what* can happen, and the adapters decide *how* it is triggered.

### Receivers are the API of the system

The system's [API](../../GLOSSARY.md#boundary) is the set of wire contracts its Receivers serve: paths, verbs, payloads, status codes and error bodies; topics and message shapes. A Receiver is where that contract is implemented, and the only place it changes. A Handler's public methods are the core's inbound port, an in-process detail no caller sees. The name "API" belongs where callers meet the system, not in the core, which is one more reason TTA has no `*API` interfaces ([ADR 0001](../adr/0001-no-inbound-port-interfaces.md)).

The system has one API per inbound Technology. The JSON API is one. The JSON view models (Component routes and Actions) are another, even while the system's own browser code is their only caller: they carry view models, not htmx, and the generated TypeScript is one client of them.

What a contract holds depends on the exchange:

- **One-way (messaging).** The contract is the message shape on the topic. The acknowledgement or offset commit is between the Receiver and the broker; the producer never sees it, so it is not part of the API. Request-reply over a broker (a reply topic) is two one-way contracts: one served by an inbound Receiver, one sent by an outbound Service.
- **Request-reply (HTTP).** The contract is the request and the response, and their formats may differ. With JSON view models, form fields come in, and an envelope, a `204` with `HX-Trigger`, or problem details go out. Every response a Receiver can give belongs to its API, errors included.

Two cases at the edge:

- A Receiver driven by a timer serves no API: nobody outside calls it.
- A Receiver on a schema another system owns, such as a supplier's delivery topic, still serves part of the system's API. The system conforms to that schema and cannot change it alone.

Services meet contracts too, but those are not the system's API:

- A Service that calls another system's API is a client of that API and conforms to it. Its role is still Service.
- An event the system publishes is a *published contract*, owned by the Service that emits it. Consumers depend on it as callers depend on the API, so changing it breaks them the same way. It is not an SPI: an SPI is an interface the core declares for what it needs.

What follows:

- A breaking change for callers is a change to a Receiver or its wire types. Refactoring a Handler cannot break a caller as long as the Receivers keep their contracts.
- Parsing at the Receiver enforces the API's input contract ([Validation](../techniques/validation/README.md)). Problem details are the error contract of the JSON APIs ([ADR 0003](../adr/0003-http-errors-are-problem-details.md)).
- The API's tests are the assembly-module tests that drive a Receiver through its Technology ([Testing](#testing)).

In the terms of DDD's strategic design: the API and the published contracts are the system's *Published Language*, offered as an *Open Host Service*. On a schema another system owns, the system is a *Conformist* on the wire. The adapter still keeps the foreign model out of the core by mapping the foreign wire types to domain values, which makes it an *Anticorruption Layer*.

### Code generated from an API description

Each API has an [API description](../../GLOSSARY.md#boundary): an OpenAPI spec for an HTTP API, an Avro schema for the messages on a channel. A module's code is held to it by generating code from it. One rule covers every format:

> Code is generated from the API description, and what is generated depends on the format: generate what the module implements or decodes into; hand-write a [Wire type](../../GLOSSARY.md#validation) only when the module needs one the generator can't give.

| Format | Generated | Hand-written | Why |
|---|---|---|---|
| OpenAPI | [Contracts](../../GLOSSARY.md#boundary) (interfaces) | Wire types (records) | the module needs a [Text wire type](../../GLOSSARY.md#validation), and JSON decodes into any record |
| Avro | Wire types (`SpecificRecord` classes) | none | a binary, typed format: the decoder needs its class, and a schema has no operations to make a Contract from |

What follows:

- **A Contract sits in its feature slice**, next to the Receiver that implements it and the Wire types it names ([ADR 0008](../adr/0008-contracts-in-their-feature-slice.md)).
- **A generated Wire type is a Wire type, not a Contract.** It stays in its Technology module, in both directions: a Receiver decodes into it, an outbound Service fills it from Domain values. An architecture test keeps it there: it is generated in an inbound or outbound module, only those modules use it, and no Handler or SPI sees it. The module graph already keeps one module's class out of `core`; the test catches a schema put into `core` to share it.
- **A generated Wire type is a [Typed wire type](../../GLOSSARY.md#validation).** A Structure error is a decode failure: on a channel it goes to the dead-letter topic, as any message that does not deserialize. `parse()` still checks the values, which no schema can express.
- **Other formats follow the same rule.** Protobuf or JSON Schema in a registry generate Wire types like Avro. The docs describe and test OpenAPI and Avro: [OpenAPI](../techniques/openapi/README.md) and [Kafka: messages to and from an external system](../technologies/kafka/README.md#schemas).

### Synchronous and asynchronous SPIs look the same

An SPI hides whether its Service answers at once or later. In the demo some suppliers take an order over synchronous REST or SOAP, and one takes it over a Kafka topic. Every supplier delivers later on Kafka, and an inbound Receiver picks the delivery up. The SPI for the Kafka supplier has the same shape as the one for a REST supplier: the asynchrony lives entirely inside the Service.

## Modules

A TTA project has a fixed set of [Module kinds](../../GLOSSARY.md#structure). The cut is one module per direction and Technology, not one per feature ([ADR 0002](../adr/0002-module-per-technology.md)).

The direction says who starts an exchange: in an inbound module the outside does (a request, a message, a timer tick), in an outbound module the core does. A reply belongs to the direction of its request. An HTTP response goes out, but it is part of the inbound Receiver that received the request, and a remote system's reply is part of the outbound Service that called it.

| Module | Holds | Depends on | Part of the system |
|---|---|---|---|
| `core` | domain, Handlers, SPIs | nothing in the project | yes |
| `inbound-<technology>` | the Receivers for one inbound Technology | `core` | yes |
| `outbound-<technology>` | the Services for one outbound Technology | `core` | yes |
| `lib-<technology>` | a [Library module](../../GLOSSARY.md#structure): code that several Technology modules share, in Cross slices only ([ADR 0007](../adr/0007-library-modules.md)) | `core` and the Technology's framework, never a Technology module | yes |
| assembly (`app-server`) | no code of its own: wiring, configuration, the tests that need the whole system | `core`, every Technology module and every Library module | yes |
| `external-<direction>-<technology>` | [External surrogates](#external-surrogates) | nothing in the system | no |
| `e2e-<tool>` | end-to-end tests that drive the running system from outside | nothing in the system | no |

```mermaid
flowchart BT
    core
    in1[inbound-http-html] --> core
    in2[inbound-kafka] --> core
    out1[outbound-postgres] --> core
    out2[outbound-kafka] --> core
    app[app-server] --> in1 & in2 & out1 & out2 & core
```

A Technology module is added when a Technology is added, never when a feature is added. Adding a tenth feature adds at most a few classes to existing modules: a Handler, a Receiver, an SPI implementation. Adding a new Technology adds exactly one module. A [Technology](../../GLOSSARY.md#the-architecture) is the wire, not the library behind it: an HTML module stays `inbound-http-html` whichever template engine renders the pages, even if it uses two.

Why one module per Technology:

- **Coherence.** Everything about "how to call a REST API" lives together. A change to the REST client setup has exactly one place to go.
- **Bounded blast radius.** Upgrading the SOAP library touches only `outbound-webservice`.
- **Configuration once.** Entity scanning, the SOAP bus, the Kafka serializer: each is set up once and used by every feature.
- **Compile-time enforcement.** The module graph makes the panel rules a compile error: `core` cannot see an adapter, and adapters cannot see each other.

The price: the module graph cannot keep feature slices apart, so feature independence needs an architecture test (see [Enforcement](#enforcement)). The approach suits projects from small to large, especially those that use many Technologies.

## Slices

Every module shares one package tree. Below the root package each class sits in one of two buckets:

- **`feature.<x>`**: one [Feature slice](../../GLOSSARY.md#structure) per feature. The same slice spans every module that has code for the feature: the Handler and SPIs in `core`, the Receivers in the inbound modules, the Services in the outbound modules. Feature slices never depend on each other.
- **`cross.<y>`**: a [Cross slice](../../GLOSSARY.md#structure) holds what several features build on: shared value types, mappers, and Handlers that several features use. Every feature may use a cross slice; a cross slice uses no feature slice, without exception. Generated [Contracts](../../GLOSSARY.md#boundary) therefore sit in their feature slice, not in a shared cross slice ([ADR 0008](../adr/0008-contracts-in-their-feature-slice.md)).

```mermaid
flowchart LR
    subgraph features
        F1[feature.fruit]
        F2[feature.dairy]
    end
    subgraph cross
        C1[cross.inventory]
        C2[cross.purchase]
    end
    F1 --> C1
    F2 --> C1
    C1 --> C2
    F1 -. never .-> F2
```

Code that two features share moves to a cross slice; neither feature imports the other. In the demo the cart Handler (`cross.cart`) hands a checked-out cart to the purchase Handler (`cross.purchase`), which is allowed because both are cross slices.

Every role class (Handler, SPI, Receiver, Service) sits under `feature` or `cross`, never directly below the root.

Slices are free of cycles: no two slices, feature or cross, depend on each other in a ring, also when each single dependency is allowed.

## External surrogates

An [External surrogate](../../GLOSSARY.md#boundary) stands in for an external system during development and test: a supplier the application orders from, or a checkout system that drives it. It can be anything from a canned answer to a full simulation. It is not part of the system, and it is not an adapter: it neither implements nor consumes a port.

- **Modules** are cut by direction and Technology like the system's own: `external-outbound-<technology>` for systems the application calls, `external-inbound-<technology>` for systems that call the application.
- **Packages**: one sub-package per external system, under `<root>.external.*`, not under an adapter package.
- **No shared types.** A surrogate shares no class with the adapter that talks to it. The contract is the wire: the same HTTP path and JSON shape, the same WSDL namespace and operation, the same topic and message shape. Where a SOAP endpoint interface is needed on both sides, it is duplicated on purpose, because in production the surrogate would not be in the same process. For the same reason, two surrogates do not share a type even when their messages have the same shape: each external system is independent, and a change to one must not affect another.
- **Runtime.** In development and test the surrogates run inside the application's process; in production they do not exist.
- **Architecture tests** exclude surrogates from the scan altogether, rather than exempting them rule by rule.

## Rules

Every rule, and what enforces it:

| Rule | Enforced by |
|---|---|
| `core` depends on no adapter module | module graph |
| adapter modules do not depend on each other | module graph |
| a Receiver never uses an SPI (nor does any other class of an inbound module) | architecture test |
| SPIs are public interfaces | architecture test |
| every role class sits under `feature` or `cross` | architecture test |
| feature slices do not depend on each other | architecture test |
| no cross slice depends on a feature slice | architecture test |
| slices are free of cycles | architecture test |
| a generated Wire type (an Avro class) lives in a Technology module and is used only there; no Handler or SPI sees it | architecture test |
| a Handler calls no Handler in a feature slice | review |
| one Technology lives in exactly one module per direction | review |
| the assembly module has no code of its own | review |
| no inbound-port interfaces; each class name's suffix matches its role and module | review |

## Enforcement

The module graph covers what crosses panels. Everything that stays inside one module, or spans modules within one package tree, needs an architecture test that scans the compiled classes of every module. Such a test must also fail when it finds nothing to check: a rule that silently matches no class gives false confidence. Inbound modules cannot be told apart from others by package, because all modules share the package tree. The test therefore recognises them by where their class files come from.

A Technique can add rules of its own to the same test. Validation, for example, forbids inbound code from constructing a domain value except through its parser, and virtual threads requires every blocking entry point to run on a virtual thread. Those rules are described with their [Techniques](../techniques/README.md).

## Testing

Where a test goes depends on what it checks:

| Code | Test | Module |
|---|---|---|
| domain, Handlers | plain unit tests, no container | `core` |
| Receivers and Services | tests against the booted system, driving the adapter through its Technology (HTTP calls, real messages, a real database) | assembly |
| logic in an adapter module beyond translating a call (a view model's calculation, error classification, a startup check) | plain unit tests | that adapter module |
| whole flows across several adapters | tests against the booted system | assembly |
| the user's view in a real browser | [end-to-end tests](../techniques/e2e-testing/README.md) | `e2e-<tool>` |

Do not unit-test a Receiver or Service by calling its methods. What can break in an adapter lives in the framework: paths, the wire format, status codes, headers, wiring. Only the booted system shows that. When a Receiver grows real logic, move the logic into a class of its own and unit-test that class.

A JSON API pays off here even when no external client needs it. Driving a new Handler or flow through HTTP in a test is faster than through a browser, so flow tests in the demo use the JSON API only. The same API is the integration point for a separate frontend, which would be a project of its own. Such tests are tests of the system's API ([Receivers are the API of the system](#receivers-are-the-api-of-the-system)).

## Applying it to a new feature

1. Pick the feature's name, and which Technologies drive it and which it needs.
2. In `core`, under `feature.<x>`: the domain types, a Handler, and an SPI for each outbound need. Unit tests next to them.
3. In each inbound module that drives the feature: a Receiver that calls the Handler.
4. In each outbound module that serves an SPI: a Service that implements it.
5. In the assembly module: a test per Receiver and Service against the booted system, and the configuration (channel names, client endpoints).
6. Anything the new feature shares with an existing one moves to a cross slice.
7. Run the build, including the architecture test.

## Applying it to a new Technology

1. Create the module `<direction>-<technology>`, depending on `core` only, and wire it into the build and the assembly module.
2. Reuse the existing SPI for the concern rather than declaring a new one. For outbound: SPI first (if new), then the Service, then the Handler method that uses it. For inbound: the Receiver maps the Technology's own message types to domain values before it calls the Handler; those message types stay in the module.
3. Configure it in the assembly module, and test it there through the Technology itself.
4. If it needs code that another module of the same Technology already has, move that code into the Technology's Library module (`lib-<technology>`, create it if needed) rather than copying it or depending on the other Technology module ([ADR 0007](../adr/0007-library-modules.md)). Code that is the same in every TTA project belongs in a [Shared library](../../GLOSSARY.md#structure) instead ([ADR 0011](../adr/0011-domain-values-generated-from-a-shared-library.md)).

## Trade-offs

- **No inbound-port interfaces** trades the textbook symmetry of hexagonal architecture for less ceremony. Mocking still works, because test frameworks can mock classes ([ADR 0001](../adr/0001-no-inbound-port-interfaces.md)).
- **Module per Technology** gives compile-time panel rules and few modules, but leaves feature independence to an architecture test ([ADR 0002](../adr/0002-module-per-technology.md)).
- **Shared package tree across modules** keeps a feature's code findable under one name. Some frameworks warn about split packages; the warning is expected.
- **Duplicated wire types in External surrogates** cost a little duplication and buy honest contracts.

## Sources

- [concepts.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/concepts.md) and the [README developer guide](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/README.md#developer-guide) of the supermarket demo
- [readme.md](https://github.com/svene/2026-07-03_quarkus_triptych-architecture-demo-sm/blob/bab5536/readme.md) of the single-module naming demo
- the [triptych skill](https://github.com/svene/2026-11-17_ai-skills/tree/544d9fe/plugins/tta/skills/triptych) and its references
- Eric Evans, *Domain-Driven Design* (2003), chapter 14 "Maintaining Model Integrity": Published Language, Open Host Service, Conformist, Anticorruption Layer
- Herberto Graça, [Explicit Architecture](https://herbertograca.com/2017/11/16/explicit-architecture-01-ddd-hexagonal-onion-clean-cqrs-how-i-put-it-all-together/)

Coverage of each source: [provenance](../provenance/).
