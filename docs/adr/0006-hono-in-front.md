# The Hono templates may render on a Front server in front of the system

A project that wants server-rendered HTML but keeps its Hono templates may run them on a [Front server](../../GLOSSARY.md#ui): a Hono process on Node in front of the system's own server, the only origin the browser talks to ([Hono in front](../techniques/hono-in-front/README.md)). The system's server stays a JSON service, as with [htmx + Hono](../techniques/htmx-hono/README.md): its [Envelopes](../../GLOSSARY.md#ui), Actions and problem details do not change. The Front server renders the Envelopes of [Component routes](../../GLOSSARY.md#ui) and [Page URLs](../../GLOSSARY.md#ui), and passes everything else through unchanged. Security stays in the system's server. Both are built by one Maven build and deployed as one unit (one pod, two containers).

This adds a second runtime, Node, to a project whose system runs on the JVM, and puts a process in the path of every request. It is the first part of a TTA project that runs outside the system yet ships with it. Undoing it later means moving the templates back into the browser or into a Java engine, and changing the deployment.

What it buys: navigation (back, forward, reload, bookmarks) and version skew, both open with rendering in the browser ([compared with server-rendered HTML](../technologies/http-json-vm/compared-with-server-html.md)), are solved by construction. A Page URL answers a whole page, and the templates are deployed with the server they render for. The browser gets HTML that holds only what is shown, and a first page in one response. The templates stay TypeScript, typed by the Java View models.

What it costs:

- Node in the build and in production;
- a second hop per request;
- a pass-through that must stay verbatim, and a system that must trust the forwarded headers only from the Front server;
- a Page table the system declares;
- a dev loop of two processes, with no browser reload yet.

htmx + Hono stays a Technique of its own, for teams that prefer one runtime and accept rendering in the browser.

## Considered options

- **Keep rendering in the browser** (htmx + Hono): one runtime and a plain JSON server, but navigation and version skew need fixes of their own, and the browser receives each whole View model.
- **Hono behind the system** (hono-behind, the umbrella project's earlier variant): the Java application calls a Hono service for its HTML. The system then knows about pages and HTML, and its Receivers answer HTML, so its JSON API and the Technology change. Security stays in Java either way. (Since added as a second Technique, in a form whose Receivers still answer JSON: [ADR 0012](0012-hono-behind.md). This decision stands.)
- **Hono inside the JVM** (GraalVM polyglot): one process and the same templates, but a GraalVM runtime, a pool of JavaScript contexts, and the system again answers HTML.
- **A Java template engine** (Qute, JTE): one runtime and checked templates, but the templates are no longer TypeScript, and the system answers HTML.
- **A version on each Envelope and Page URLs answered by a static shell**: the fixes the open topics propose for rendering in the browser. They keep one runtime, but each is new code in the extension, and the View model still reaches the browser whole. (Since decided for htmx + Hono: every Page URL answers the static shell, and version skew is either accepted or fixed by a reload when the Bundle version changes, carried in a response header rather than on the Envelope; see [compared with server-rendered HTML](../technologies/http-json-vm/compared-with-server-html.md#version-skew). This decision stands.)
