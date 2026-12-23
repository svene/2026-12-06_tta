# Triptych Architecture

The Triptych architecture (TTA) is a variant of hexagonal architecture. This repo is the single place that defines it.

## The architecture

**Triptych architecture**:
A variant of hexagonal architecture drawn as three panels: inbound adapters | core | outbound adapters. It names its parts by role (Receiver, Handler, SPI, Service), not by port and adapter.
_Avoid_: hexagonal architecture, ports and adapters (when the Triptych variant is meant)

**TTA**:
Short for Triptych architecture.

**Core**:
The middle panel. It holds the domain, the Handlers and the SPIs, and depends on no adapter.
_Avoid_: hexagon, application

**Technique**:
A way of building software that a TTA project may adopt, chosen over alternatives (e.g. validation by "parse, don't validate", htmx + Hono, virtual threads, spec-first OpenAPI). TTA is the umbrella that every Technique fits into, not a Technique itself.
_Avoid_: pattern, plugin; Technology (for a way of building)

**Technology**:
What an adapter's wire looks like: a protocol and, where it differs, its representation (Kafka, Postgres, HTTP with a JSON API, HTTP with JSON view models, HTTP with HTML). For a request-reply protocol, whose request and response formats may differ, the representation is the one that sets the Technology apart, usually the response's (form fields come in for several). Libraries behind the wire, such as a template engine, are implementation details and not part of a Technology. Adopting a Technology adds a Technology module.
_Avoid_: Technique (for a product or protocol)

## Roles

**Handler**:
A use case of the core. Its public methods are exactly the inbound port; there is no separate inbound-port interface.
_Avoid_: API, primary port, inbound port interface, use-case service

**SPI**:
An outbound port: an interface declared by the core for something it needs from outside.
_Avoid_: secondary port, repository interface (as a role name)

**Receiver**:
An inbound adapter. It turns an outside event (a request, a message, a timer tick) into a call on a Handler. An EventReceiver is the one kind that calls no Handler: it observes an event the core fires and sends a UI event on the [Push channel](#ui) the browser opened ([Server push](docs/techniques/server-push/README.md)).
_Avoid_: primary adapter, controller, resource, consumer (as a role name)

**Service**:
An outbound adapter. It implements an SPI with one concrete technology.
_Avoid_: secondary adapter

## Structure

**Technology module**:
A module that holds the adapters for one direction (inbound or outbound) and one technology. The direction says who starts an exchange: the outside (inbound) or the core (outbound). A reply belongs to the direction of its request, so an HTTP response is part of the inbound module. It is added when a technology is added, never when a feature is added.
_Avoid_: adapter module per feature

**Module kind**:
One of the fixed kinds of module in a TTA project: core, Technology modules (inbound or outbound), the assembly module, Library modules, External surrogate modules and end-to-end test modules. Core, the Technology modules, Library modules and the assembly module are part of the system; core, inbound and outbound are the three parts of the triptych. A [Front server](#ui) module is deployed with the system, but is not part of it.

**Library module**:
A module, `lib-<technology>`, that holds code which several Technology modules of one project share, inbound or outbound alike. Not a part of the triptych and not a Technology module: it has only Cross slices, no Receivers, SPIs, Handlers or Services, and depends on core and the Technology's framework, never on a Technology module. Code that is the same in every TTA project is in a Shared library instead. See [ADR 0007](docs/adr/0007-library-modules.md).
_Avoid_: shared module, common module

**Shared library**:
A released artifact that every TTA project may depend on, for code that is the same in all of them, such as the Problem details of the inbound HTTP modules or the support code of parsing into a Domain value. A project uses it at a pinned version and never edits it. Code that only the modules of one project share goes into a Library module instead. See [ADR 0011](docs/adr/0011-domain-values-generated-from-a-shared-library.md).
_Avoid_: common library, commons, framework

**Feature slice**:
The code of one feature across all modules, under one shared package. Feature slices never depend on each other.
_Avoid_: vertical slice module, feature module

**Cross slice**:
Code that every feature slice may use: shared value types, mappers, and Handlers that several features build on. A Handler may call a Handler in a cross slice, never one in a feature slice.
_Avoid_: common, shared, util

## Boundary

**API**:
The wire contracts the system's Receivers serve, one API per inbound Technology: for HTTP the requests and every response, errors included; for messaging the message shapes. A JSON API is one API, JSON view models are another. A Handler's public methods are not the API but the core's inbound port. See [Receivers are the API of the system](docs/architecture/README.md#receivers-are-the-api-of-the-system).
_Avoid_: `*API` interface; API (for a Handler)

**API description**:
The document, written first, that a Technology module's API is held to: an OpenAPI spec, an Avro schema, an AsyncAPI document. Code is generated from it; what is generated depends on the format.
_Avoid_: schema (for the whole document; OpenAPI and Avro use it for one message shape), spec (outside OpenAPI)

**Contract**:
An interface generated from a module's OpenAPI spec (its API description), one per tag, named `<Tag>Contract`. It fixes the paths, verbs, media types and parameters; the feature's Receiver implements it and declares none of them itself. It is not a port of the core. See [OpenAPI](docs/techniques/openapi/README.md).
_Avoid_: `*API` interface, server stub, port (for a Contract)

**Contract test**:
The tests that hold a module's code to its OpenAPI spec, in five layers: the build compiles the Receivers against their Contracts; a structural test compares each Wire type with its schema; a test sends each request example without one required field; every booted test's exchanges are validated against the spec; and a final test fails on any documented response that no test produced. See [OpenAPI: Testing](docs/techniques/openapi/README.md#testing).
_Avoid_: consumer-driven contract test (a different thing: the caller states the contract)

**External surrogate**:
A stand-in for an external system that runs next to the application in development and test, from a canned answer to a full simulation. It is not part of the system: it shares no types with adapters, and its only contract is the wire protocol.
_Avoid_: external stub, simulator, mock, fake, adapter

**Invalid-input test**:
A booted test that sends what the spec forbids on purpose (a missing field, a wrong type, an unknown path). The Contract test does not validate its request and does not count its exchange as undocumented; it still validates its response.
_Avoid_: negative test (too broad)

## UI

**View model**:
The data one UI component shows, shaped for that component rather than for the domain. It belongs to the inbound module that serves it, never to the core.
_Avoid_: DTO, model (unqualified)

**Component route**:
A named URL that answers the View model of one UI component, for reading only. It is not a REST resource: it names a piece of UI, not a domain entity.
_Avoid_: page endpoint, REST resource (for this kind)

**Envelope**:
A response that pairs a View model with the name of the Component route it renders as, so the browser knows how to render the data from the data alone.
_Avoid_: wrapper

**Page envelope**:
The Envelopes of all Component routes of one page, in order, together with the page's name: `{page, parts: [{route, vm}, …]}`. A Page URL answers it with Hono behind and with Jablona, to a caller that does not ask for HTML; the templates render from it. See [Hono behind](docs/techniques/hono-behind/README.md).
_Avoid_: page model, composite

**Action**:
A request from the UI that changes state, sent to its own URL rather than to a Component route. Its successful answer carries nothing to render, only what the UI should do next: fire a UI event or navigate.
_Avoid_: command, form post (for the general case), mutation endpoint

**UI event**:
A named signal an Action or the server sends to the browser, optionally with the id of the changed record, on which the components showing the changed data fetch their Component route again. A component that shows one record fetches only on the UI events with its id. On a Push channel the id travels in the message's data, never in the SSE `id:` field. A UI event never carries what to show ([ADR 0009](docs/adr/0009-signals-not-content.md)).
_Avoid_: domain event (for this kind), trigger

**Push channel**:
A long-lived connection on which the server sends an open page messages it did not ask for: UI events, or content to swap. SSE, a WebSocket and a streamed multipart answer are push channels; polling is not one. In TTA a page opens one, `GET /ui-events`, and it carries only UI events.
_Avoid_: socket, live connection, subscription

**Fan-out**:
What carries a UI event from the replica it arises on to every replica, so each can send it on the Push channels open there: Kafka, Postgres `LISTEN`/`NOTIFY` or Redis pub/sub. One replica needs none. Not the parallel calls inside one request, which [structured concurrency](docs/techniques/virtual-threads/structured-concurrency.md) also calls fan-out. See [Server push](docs/techniques/server-push/README.md#delivery-sse).
_Avoid_: broadcast (that is `UiEventsSSE` sending a UI event to everyone), message bus

**Catch-up**:
The fetch every listening component makes when the Push channel opens, the first time included, signalled by the UI event `ChannelOpened`. The server sends the same UI event on the open channels after a gap in the Fan-out. It reads what the UI events lost while the channel was down would have signalled; there is no replay.
_Avoid_: resync, replay (for this kind)

**Audience**:
Who a UI event reaches: everyone, a tenant, a role or a user, taken from the identity the Push channel opened with, never chosen by the page. Named by a path of stable ids that starts with the tenant, such as `t20260131-1/role/clerk`. A component narrows further by the id in the browser.
_Avoid_: topic, room, group, subscription (for this kind)

**Pending**:
The stored state of work an Action started and that has not finished. The Component route renders it, and while it lasts the component also polls; the page never holds a pending indicator of its own.
_Avoid_: loading, spinner state (for this kind)

**Front server**:
A server process in front of the system's own server and the only origin the browser talks to. It renders the system's Envelopes into HTML and passes every other request through unchanged, except that it adds the translated text to the violations of Problem details; it holds no Receiver and makes no security decision. It is built and deployed with the system, as the same version. A name that joins two servers lists them in the order a request reaches them: `hono-quarkus` is Hono in front of Quarkus, `quarkus-hono` would be Hono behind it.
_Avoid_: BFF, proxy, gateway (for this kind), Hono server

**Render server**:
A server process behind the system's own server that turns Envelopes and Page envelopes into HTML, and with i18n adds the translated text to Problem details. Only the system calls it. It never calls the system, gets no credentials and makes no security decision. It is built and deployed with the system, as the same version. See [ADR 0012](docs/adr/0012-hono-behind.md).
_Avoid_: Front server (that one is in front), render service, template engine, Hono server

**Page URL**:
A URL the user navigates to, bookmarks and reloads, which answers a whole page: the path htmx pushes into the history. It names a page, not a Component route, and may share its path with an Action, which uses another method.
_Avoid_: route (unqualified), page route

**Page table**:
The mapping from each Page URL to the page's title (a Message code where the UI is translated) and the Component routes, in order, whose Envelopes make up that page. The system declares it, as it declares the route names: in its own language, or with an OpenAPI spec of the view models in TypeScript typed against the spec. The Front server reads it; with browser rendering the shell reads it. With a Render server and an OpenAPI spec it holds only the titles and the Menu's order: the spec and the page's Receiver method say what the page is made of.
_Avoid_: route table (that one maps route names to templates), sitemap

**Default page**:
The page an HTML UI shows for `/`: the first entry of the Page table, by rule. `/` redirects to its Page URL, wherever the templates run.
_Avoid_: home page, start page

**Menu**:
The navigation bar of an HTML UI, one entry per page, the Default page first, drawn from the Page table in the table's order. Each entry is a link to its Page URL; whether htmx loads it in place or the browser loads it as a plain page is the project's choice.
_Avoid_: nav, navigation bar (in prose)

**Bundle version**:
The identifier of the browser code an HTML UI runs, which changes whenever that code changes. With browser rendering the server states the Bundle version it serves on every answer to htmx, and an open page whose own differs reloads. Templates that run on a server have none: they are deployed with the system.
_Avoid_: app version, release (for this kind), build number

## Messaging

**Unprocessable message**:
A message a consumer cannot read at all: it doesn't deserialize, it is a tombstone, or it lacks the structure the Receiver needs. Retrying it fails the same way every time, so it goes to the Dead-letter topic.
_Avoid_: invalid message (for this kind), poison pill (for the rule; poison pill names the effect of stopping on one)

**Invalid message**:
A message that is well-formed but breaks a domain constraint, found by parsing it into a domain value. It is a business rejection, not a technical failure: recorded with its content and skipped.
_Avoid_: unprocessable message, bad message

**Transient failure**:
A failure caused by something outside the message, such as a database or schema registry that is down. Retrying later can succeed.
_Avoid_: error (unqualified)

**Dead-letter topic**:
A topic that keeps the original bytes of each Unprocessable message from one source topic, with the reason, so it can be inspected and replayed. Its volume is alerted on: a record there means something is broken.
_Avoid_: error topic, rejected topic (a separate topic for business rejections)

**Snapshot topic**:
A keyed topic whose messages are the latest state of an entity rather than events; only the newest message per key counts.
_Avoid_: event topic (for this kind)

## Validation

**Validation**:
Checking that Untrusted input is fit to enter the core: that it can be read, has the right structure and satisfies the Domain constraints. Every project validates; Hand-written validation and parsing into a Domain value are two ways to do it. Business rules are decided after it and are not part of it.
_Avoid_: validation for the domain layer alone (say Domain constraint or Parse)

**Hand-written validation**:
Validation written as code in the Receiver, one `if` and message per rule, that accepts or rejects the input but produces no Domain value. What a project has without the validation Technique.
_Avoid_: basic validation, manual validation

**Domain value**:
A core type that exists only if its domain constraints hold. Untrusted input becomes one only by parsing.
_Avoid_: validated object, entity (for this), DTO

**Parse**:
Turning untrusted input into a Domain value, or into the reasons it cannot be one. The check produces the type, so it cannot be skipped.
_Avoid_: validate (for this), convert

**Parse result**:
What parsing returns: either the Domain value itself or Invalid. Its caller handles both, exhaustively.
_Avoid_: Valid wrapper, Optional, validation result

**Invalid**:
The Parse result for input that breaks one or more Domain constraints. It carries every violation, each with its path (the field and, in a list, the item index), message and value.
_Avoid_: error, failure, Unparseable

**Untrusted input**:
Data that comes from outside the application through an inbound adapter: a request, a form, a message. It reaches the core only as a Domain value made by parsing.
_Avoid_: user input (it need not come from a user), raw data

**Trusted data**:
Data that the core built or already checked, such as a row read back from its own database or an in-process event. It may build a Domain value directly; a violation is then a programming error.
_Avoid_: safe data, internal input

**Domain constraint**:
A rule a Domain value's components must satisfy that depends on the values alone, such as "not blank" or "at most 2000". Declared once, on the Domain value.
_Avoid_: validation rule (unqualified), business rule

**Wire type**:
The type an inbound adapter reads untrusted input into: a request record, a generated message class, form fields. It belongs to its Technology module and carries no constraints.
_Avoid_: DTO, request model

**Typed wire type**:
A Wire type whose fields have the types the contract promises, such as a number for a number. The deserializer rejects a wrong type before parsing.
_Avoid_: strict DTO

**Text wire type**:
A Wire type that reads every value field as text, whatever type the contract promises. The Domain value's text parse checks it, so a wrong type is reported like a Domain constraint. The contract stays typed: a caller who follows it cannot tell the two wire types apart.
_Avoid_: all-text DTO, string API

**Structure error**:
Input that lacks a field or has one of the wrong type. A Typed wire type finds it before parsing; with a Text wire type, the text parse reports it in Invalid.
_Avoid_: validation error

**Business rule**:
A rule that depends on the current state, such as enough stock. The Handler decides it after parsing and answers with an outcome; it is not validation.
_Avoid_: validation, Domain constraint

**Field constraints**:
The Domain constraints of a form's fields that a browser can check itself, as HTML attributes (`required`, `min`, `maxlength`, …). The server derives them from the Domain value when it builds the form's View model; they check nothing on the server and only spare the user a request. See [ADR 0005](docs/adr/0005-form-errors-are-problem-details.md).
_Avoid_: client-side validation, HTML5 validation, form rules

**Form problems extension**:
The browser extension that shows the Problem details an Action answers to a form: each violation at the field its pointer names, through the browser's Constraint Validation API, and any other problem as text for the whole form. It belongs to validation, not to rendering.
_Avoid_: form errors, error fragment, error envelope

## HTTP errors

**Problem details**:
The body of every error an HTTP JSON API or an Action answers: an RFC 9457 `application/problem+json` object with `type`, `title`, `status` and, when the type alone does not explain it, `detail`. Violations go in its `errors` member, each a `detail`, a JSON Pointer into the request body and, with the validation Technique, a Message code with its parameters. See [ADR 0003](docs/adr/0003-http-errors-are-problem-details.md).
_Avoid_: error body, error response (unqualified), problem JSON

**Problem type**:
The URI in a Problem details' `type` member that names the kind of error, so a client can switch on it. Plain errors use `about:blank`; invalid input and each Business rule have one of the application's own absolute URIs, kept stable once published.
_Avoid_: error code, error type

## Messages

**Message code**:
The key of a message a user may read, sent with its parameters instead of the text, such as a constraint's message key or a Problem type. It becomes text in the User's language where the templates run: in the browser, on the Front server or Render server, or in the system's server with Jablona. See [ADR 0010](docs/adr/0010-message-codes-translated-where-templates-run.md).
_Avoid_: error code, message key (for the wire), i18n key

**Message catalog**:
The texts of all Message codes in one language, served by the application wherever its templates run. The browser, or the server that renders the page, looks up every message the user reads in it, the browser's own form checks' included.
_Avoid_: resource bundle, translation file, dictionary

**Language setting**:
The language the user chose in the application, kept in the browser. It takes precedence over the browser's own languages.
_Avoid_: locale (for the setting), preferred language

**User's language**:
The language a page is shown in: the Language setting, else the first of the browser's languages that has a Message catalog, else English.
_Avoid_: locale, current language

## Tooling

**tta Scaffolder**:
The generator that creates a new TTA project from a set of choices (Java version, which Technologies and Techniques), without AI. It holds the single copy of each Technique's code, as templates.
_Avoid_: setup guide, starter

**Technique skill**:
An agent skill that adds one Technology or Technique to a project the tta Scaffolder made, from the patch the Scaffolder prints, and checks a project for conformance with it. This repo defines the rules; the skill applies and checks them.
_Avoid_: Technique (for the skill itself)
