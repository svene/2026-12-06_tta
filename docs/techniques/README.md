# Techniques

A [Technique](../../GLOSSARY.md#the-architecture) is a way of building something that fits into TTA. Each one has a concept page (`README.md`) and a page on how Quarkus and Maven realise it (`quarkus.md`, or for Hono in front, [a Technology page](../technologies/hono-quarkus/README.md)).

| Technique | What it does |
|---|---|
| [Validation: parse, don't validate](validation/README.md) | untrusted input becomes a domain value only through its parser |
| [Virtual threads](virtual-threads/README.md) | request/response code is plain blocking code on a virtual thread |
| [htmx + Hono](htmx-hono/README.md) | the browser side of [HTTP with JSON view models](../technologies/http-json-vm/README.md): Hono templates render View models in the browser |
| [Hono in front](hono-in-front/README.md) | the browser side of [HTTP with JSON view models](../technologies/http-json-vm/README.md): the same Hono templates render on a Front server in front of the system, and the browser gets HTML |
| [Hono behind](hono-behind/README.md) | the browser side of [HTTP with JSON view models](../technologies/http-json-vm/README.md): the same Hono templates render on a Render server that the system calls, and the browser gets HTML |
| [Jablona](jablona/README.md) | the browser side of [HTTP with JSON view models](../technologies/http-json-vm/README.md): templates written in Java render in the system's own server, and the browser gets HTML |
| [End-to-end testing](e2e-testing/README.md) | tests that drive the running system through a real browser |
| [OpenAPI: spec-first Contracts](openapi/README.md) | an inbound HTTP module's API is written first as an OpenAPI spec, and the code and its tests are held to it |
| [i18n](i18n/README.md) | the UI in the user's language: text is a Message code until the templates run, and is looked up in a Message catalog there |
| [Server push](server-push/README.md) | the server tells an open page that something changed with a UI event, and the components that show it fetch again; `htmx.md` has the browser side |

Which UI approach fits a project, among these four and the server-rendered ones that are not Techniques yet: [Choosing a UI approach](choosing-a-ui.md).

Every way the server can tell an open page that something changed (polling, SSE, WebSockets, streamed multipart; signals or content), compared with the evidence behind the rules of [Server push](server-push/README.md): [Choosing how the server pushes to the browser](choosing-server-push.md).

The [Technologies](../technologies/README.md) are the wires a Technique may work with.
