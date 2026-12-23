# Choosing a UI approach

A guide, not a Technique: it compares the ways a TTA system can serve a browser UI and says when each one fits. No approach is recommended for every project. The choice depends on what the UI must do, what the team wants to run in production, and which template language it prefers.

## What it is

Every approach builds the same kind of application: a hypermedia application in which htmx makes the requests and swaps HTML. [Actions](../../GLOSSARY.md#ui) change state and answer a [UI event](../../GLOSSARY.md#ui); the components that show the changed data fetch themselves again. The approaches differ in two things only:

- **where the template runs**: in the browser, in the system's own server, or in a second process in front of it or behind it;
- **its language**: Hono `html` templates in TypeScript, or Java: [Jablona](jablona/README.md) or a template engine with its own language.

The core and the outbound modules are the same in all of them. What changes is the inbound HTTP module and whatever runs beside the system.

### The approaches

| Approach | Where the HTML is made | What the system's server answers the UI | In TTA |
|---|---|---|---|
| [htmx + Hono](htmx-hono/README.md) | in the browser, by Hono templates in the bundle | [Envelopes](../../GLOSSARY.md#ui) (JSON) | a Technique |
| [Hono in front](hono-in-front/README.md) | on a [Front server](../../GLOSSARY.md#ui), a Hono process in front of the system | Envelopes (JSON), to the Front server | a Technique |
| [Hono behind](hono-behind/README.md) | on a [Render server](../../GLOSSARY.md#ui), a Hono process the system's server calls over HTTP | HTML, rendered for it by the Render server; Envelopes (JSON) to a caller that does not ask for HTML | a Technique |
| [Jablona](jablona/README.md) | in the system's server, by templates written in Java | HTML; Envelopes (JSON) to a caller that does not ask for HTML | a Technique, prototyped |
| A Java template engine (Qute, JTE) | in the system's server | HTML | not yet |
| Hono inside the JVM | in the system's server, through GraalVM polyglot | HTML | not yet |

```mermaid
flowchart TB
    subgraph A [htmx + Hono]
        direction LR
        B1[browser + Hono templates] -->|GET Component route| S1[system]
        S1 -.->|Envelope| B1
    end
    subgraph B [Hono in front]
        direction LR
        B2[browser] -->|GET Page URL| F2[Front server: Hono]
        F2 -->|GET Component route| S2[system]
        S2 -.->|Envelope| F2
        F2 -.->|HTML| B2
    end
    subgraph C [Jablona, Java template engine, Hono inside the JVM]
        direction LR
        B3[browser] -->|GET Page URL| S3[system + templates]
        S3 -.->|HTML| B3
    end
    subgraph D [Hono behind]
        direction LR
        B4[browser] -->|GET Page URL| S4[system]
        S4 -->|Envelopes| H4[Render server]
        H4 -.->|HTML| S4
        S4 -.->|HTML| B4
    end
    A ~~~ B ~~~ C ~~~ D
```

A solid arrow is a request, a dashed one its answer.

The two approaches that are not Techniques yet, and a simpler form of Hono behind, were each built in the [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/tree/c936155), on Spring Boot and Quarkus. Each of the two would fit TTA the same way: only the inbound HTTP Receivers and their Technology change. Making one a Technique means a new `docs/techniques/<technique>/`.

## Compared

The first eight axes are those of [HTTP with JSON view models compared with server-rendered HTML](../technologies/http-json-vm/compared-with-server-html.md), which explains each one between the browser and the server. The other five are added here: translation, deployment, security, how the approaches move into each other, and what the team needs to know.

| Axis | htmx + Hono | Hono in front | Java template engine | Hono behind | Jablona | Hono inside the JVM | Remarks |
|---|---|---|---|---|---|---|---|
| [Navigation](../technologies/http-json-vm/compared-with-server-html.md#navigation) | ✓ every Page URL answers the static shell, which fills itself from the address | ✓ ① | ✓ ① | ✓ ① | ✓ ① | ✓ ① | ① back, reload and bookmarks work: a [Page URL](../../GLOSSARY.md#ui) answers a whole page |
| [Version skew](../technologies/http-json-vm/compared-with-server-html.md#version-skew) | ~ accepted, or fixed by a reload when the [Bundle version](../../GLOSSARY.md#ui) changes; the Scaffolder generates the reload since 1.5.0 | ✓ ① | ✓ ① | ✓ ① | ✓ ① | ✓ ① | ① the templates deploy with the server they render for |
| [First paint](../technologies/http-json-vm/compared-with-server-html.md#first-paint) | ✗ three round trips: shell, bundle, Envelope | ~ ① | ✓ ② | ~ ① | ✓ ② | ✓ ② | ① one response, but two hops<br>② one response |
| [Without JavaScript](../technologies/http-json-vm/compared-with-server-html.md#without-javascript) | ✗ the page stays blank | ✓ ① | ✓ ① | ✓ ① | ✓ ① | ✓ ① | ① pages render |
| [Data exposure](../technologies/http-json-vm/compared-with-server-html.md#data-exposure) | ~ the browser receives the whole View model | ✓ ① | ✓ ① | ✓ ① | ✓ ① | ✓ ① | ① the browser receives only what is rendered |
| [Typing](../technologies/http-json-vm/compared-with-server-html.md#typing) | ✓ ① | ✓ ① | ✓ JTE compiled, Qute checked in the build | ✓ ① | ✓ compiled as Java, with the View model and the texts | ✓ ① | ① TypeScript, typed by the Java View model |
| [Testing and contracts](../technologies/http-json-vm/compared-with-server-html.md#testing-and-contracts) | ✓ the answers are JSON: tested without a browser, and an OpenAPI spec applies | ✓ the system answers JSON: tested without a browser, and an OpenAPI spec applies; plus tests of the Front server | ~ the answers are HTML: tests assert on markup, and OpenAPI says little | ✓ the same URLs answer JSON to a test, whole pages included, and an OpenAPI spec applies to the JSON; plus tests of the Render server | ✓ the same URLs answer JSON to a test, whole pages included; an OpenAPI spec was not tried | ~ the answers are HTML; the templates can be rendered in a JVM test |  |
| [Template syntax](../technologies/http-json-vm/compared-with-server-html.md#template-syntax) | ① | ① | the engine's own | ① | Java, with the markup in template literals | ① | ① TypeScript template literals |
| [Translation](i18n/README.md) | ~ in the browser: about 10 KB gzipped more in the bundle, and a catalog per language | ✓ on the Front server; the browser gets finished text | ① | ✓ on the Render server; the browser gets finished text | ✓ in the system; the browser gets finished text; ICU4J, 15 MB | ① | ① on the server, where the HTML is made; not worked out yet |
| [Deployment](#deployment) | ✓ a plain JDK; Node only in the build | ~ JVM + Node: one pod, two containers | ✓ a plain JDK | ~ JVM + Node: one pod, two containers | ✓ a plain JDK; Node only in the build | ~ a GraalVM JDK |  |
| [Security](#security) | ✓ ① | ~ all in the system, but the Front server must pass credentials and redirects on unchanged | ✓ ① | ✓ all in the system; the Render server gets no credentials | ✓ ① | ✓ ① | ① all in the system |
| [Switching approach later](#switching-approach-later) | ✓ ① | ✓ ① | ✗ every template is rewritten | ✓ ① | ~ the markup moves, every `${…}` is rewritten | ✓ ① | ① the templates move unchanged; only the glue changes |
| [What the team needs](#what-the-team-needs) | TypeScript; the browser extension's code | ① | the engine | ① | Java; a young engine we maintain ourselves | TypeScript; GraalVM polyglot | ① TypeScript; Node in production |

✓ an advantage, ~ a cost most projects can live with, ✗ a real cost or an open problem. A circled number points to the remark of the same number in its row. Template syntax and what the team needs are matters of taste, so they are not marked; nor is translation where it is not worked out.

"Pages render" without JavaScript holds for reading. An Action answers `204` and a UI event in every approach, so a change still needs htmx.

### Deployment

- **htmx + Hono**: one process on a plain JDK. The server serves JSON and static files; it is the easiest native image. Node runs in the build, for the type check and the bundle.
- **Hono in front**: two runtimes in production, built by one build and deployed as one unit: on Kubernetes, one pod, the Front server on the public port and the system on the pod's `localhost` ([Hono in front: Deployment](hono-in-front/README.md#deployment)). The system can still be a native image.
- **A Java template engine**: one process on a plain JDK; Qute and JTE run in a native image too. No Node at all.
- **Hono behind**: two runtimes; the system calls the Render server for each page or fragment, one local HTTP round trip, JSON out and HTML back. It is the same shape as Hono in front with the roles swapped: one build and one pod, the system on the public port, the Render server's port in no Service ([Hono behind: Deployment](hono-behind/README.md#deployment)). So there is no version skew. A crashed Render server takes the whole pod out of the Service, so it isolates failures no better than Hono in front. Deployed apart, the render tier would scale and release on its own, but the two meet in mismatched versions, like the browser bundle does; that is a decision of its own.
- **Jablona**: one process on a plain JDK, and Node in the build only, for the browser code. Its own example runs as a native image; a whole TTA project was not tried.
- **Hono inside the JVM**: one process, but on a GraalVM JDK, with a pool of JavaScript contexts (a context is not thread-safe) and memory for each. Polyglot in a native image was not tried, which in practice rules the native image out.

### Security

In every approach the system's server authenticates and authorises; no template makes a security decision.

- **htmx + Hono** sends the whole View model to the browser, so a View model holds only what its user may see.
- **Hono in front** puts a process between the browser and the system. It must pass credentials, redirects and `Set-Cookie` on unchanged, set fresh forwarded headers, and never render a `401` or `403`; the system trusts the forwarded headers only from the Front server ([Hono in front: Security](hono-in-front/README.md#security)).
- **Hono behind** puts nothing between the browser and the system, so the only forwarded headers to trust are an Ingress's, by the framework's standard configuration. The Render server gets View models that are already authorised, the user's language and no credentials ([Hono behind: Security](hono-behind/README.md#security)).
- **Jablona**, **a Java engine** and **Hono inside the JVM** add nothing to secure beyond the system itself.

### Switching approach later

The four Hono approaches share their templates, their View models and the names generated from Java. Switching between them swaps only the glue: the browser extension, the Front server, the filters and Render server, or the GraalVM bridge. The browser-rendered projects were made from the GraalVM ones by deleting the rendering layer. A Java template engine shares the View models but not the templates, so moving to or from it rewrites every template. Jablona is in between: its markup and structure are those of a Hono template, but each `${…}` is Java and has to be rewritten.

### What the team needs

- **TypeScript** for the four Hono approaches; the templates are plain functions over template literals.
- **Node in production** for Hono in front and Hono behind: one more runtime to patch, monitor and debug, and two log streams to correlate.
- **GraalVM polyglot** for Hono inside the JVM: few developers know it, its stack traces mix Java and JavaScript, and its tooling and examples are thin.
- **The browser** for htmx + Hono: the team owns a small htmx extension, and a template error happens on the user's device, invisible to the server's logs.
- **Java** for Jablona; only the small browser bundle is TypeScript. The engine is young, we maintain it ourselves, and its IntelliJ plugin is a prototype.
- **A Java engine's syntax and tags** for Qute or JTE, with mature editor support and nothing outside Java.

## Choose it when…

### htmx + Hono

Choose it when the UI is behind a login, the team wants one runtime in production and a server that answers only JSON, and wire tests and an OpenAPI spec of the UI's routes matter. A native image is easiest here.

Accept that the UI needs JavaScript, the first paint waits for three round trips, the browser sees every View model whole, and an open page reloads after a deploy that changes the bundle, which loses unsaved input (the Scaffolder generates this since 1.5.0).

None of this rules the approach out. These costs come from rendering in the browser, not from htmx or Hono: an application rendered in the browser with Angular or React has them too. A team that would accept one of those can accept htmx + Hono. What such a framework has ahead is a mature router, where this approach relies on its own small extension.

### Hono in front

Choose it when the UI should be server-rendered (back, reload and bookmarks work; one response for the first page; the View model stays on the server), the templates should be TypeScript, and the system should stay a JSON service with its tests and contract unchanged.

Accept Node in production, a second hop per request, a pass-through that must stay verbatim, a [Page table](../../GLOSSARY.md#ui) the system declares, and a dev loop of two processes ([ADR 0006](../adr/0006-hono-in-front.md)).

### Hono behind

Choose it when the UI should be server-rendered with TypeScript templates, as with Hono in front, but no request should go through a proxy: the system stays the only origin, with its standard configuration behind an Ingress, and keeps control of its pages. A whole page can be tested as JSON, without a browser.

Accept Node in production, an HTTP round trip inside every render, more code on the Java side (filters, page assembly, client, error pages), and URLs that answer HTML or JSON depending on `Accept`. With OpenAPI, a new page needs a path in the spec and a Receiver method, and a part from another feature slice loads with a second request ([ADR 0012](../adr/0012-hono-behind.md)). It was tried on Kubernetes behind Traefik only (k3d), with one replica.

### Jablona

Choose it when the UI should be server-rendered, the team wants to write its templates in Java, with the markup in place as in Hono, and production should be one process on a plain JDK. The Receivers keep answering JSON, so pages and components are tested without a browser.

Accept an engine we maintain ourselves, with editor support that is still a prototype; 15 MB more with i18n; and templates that move to a Hono approach only by rewriting their `${…}` ([ADR 0013](../adr/0013-jablona.md)). The Scaffolder does not generate it yet ([svene/2026-11-29_tta-scaffolder#109](https://github.com/svene/2026-11-29_tta-scaffolder/issues/109)). An OpenAPI spec of the view models was not tried.

### A Java template engine

Choose it when the team wants to stay in Java, run one process on a plain JDK, and use a mature engine that others maintain. Qute on Quarkus and JTE are checked in the build; both run in a native image.

Accept the engine's own syntax, tests that assert on HTML, a system that answers HTML (an OpenAPI spec says little about it), and that the templates cannot move to the browser or a Front server without a rewrite.

### Hono inside the JVM

Choose it when the UI should be server-rendered with TypeScript templates, and there must be exactly one deployable and no Node in production.

Accept a GraalVM JDK, a context pool to size and tune, no native image, a system that answers HTML, and a runtime few developers know.

### Quick picker

```mermaid
flowchart TD
    Q1{Must pages work without JavaScript,<br/>or the View model stay off the browser?}
    Q1 -->|no| Q2{One runtime in production,<br/>JSON-only server?}
    Q2 -->|yes| HH[htmx + Hono]
    Q2 -->|no| Q3
    Q1 -->|yes| Q3{Templates in TypeScript?}
    Q3 -->|no, in Java| Q6{Markup with plain Java in place,<br/>or a mature engine?}
    Q6 -->|plain Java in place| JA[Jablona]
    Q6 -->|a mature engine| JT[a Java template engine]
    Q3 -->|yes| Q4{Node in production acceptable?}
    Q4 -->|no| JVM[Hono inside the JVM]
    Q4 -->|yes| Q5{May a Node process pass on<br/>every request?}
    Q5 -->|yes, the Java side stays nearly unchanged| HF[Hono in front]
    Q5 -->|no, the system is the only origin| HB[Hono behind]
```

## Not covered yet

- **Spring.** Every Technique and Technology page here is written for Quarkus. The umbrella project built most of the approaches on Spring Boot too; a Spring version of Hono in front would be `hono-spring` ([Front server](../../GLOSSARY.md#ui)).
- **Hono without a JVM.** A system written in TypeScript and rendered by Hono in one process is the simplest stack of all, but it gives up the Java system TTA describes. The umbrella project has it as a pattern showcase.

## Sources

- [HTTP with JSON view models compared with server-rendered HTML](../technologies/http-json-vm/compared-with-server-html.md): the axes, browser against server.
- [Hono in front](hono-in-front/README.md) and its prototype (2026-12-10); [ADR 0006](../adr/0006-hono-in-front.md) and its considered options.
- [Hono behind](hono-behind/README.md) and its prototype (2026-12-22); [ADR 0012](../adr/0012-hono-behind.md).
- [Jablona](jablona/README.md) and its prototype (2026-12-23); [ADR 0013](../adr/0013-jablona.md).
- The [hypermedia/htmx umbrella project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project/tree/c936155) @c936155: docs/Variant-Comparison.md (Axis 1 "Where the HTML is generated", Axis 5, "Architecture trade-offs", "Net", "Low lock-in", "When each model makes sense"), docs/Variants.md.
- The design discussion of 2026-12-10, recorded in [FOLLOW-UPS](../../FOLLOW-UPS.md): no single recommended approach; the approaches to compare.
