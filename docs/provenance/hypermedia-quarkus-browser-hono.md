# svene/2026-09-03_hypermedia-quarkus-browser-hono @ 5b8da7f

The hono repo: a person-list demo that first ran Hono templates in the browser over `{route, vm}` envelopes. Its wire went into [HTTP with JSON view models](../technologies/http-json-vm/README.md). Its browser side is the htmx-hono Technique, which is not written yet. The person demo (people, their table and editor) is an illustration only.

## architecture.md

| Section | Destination |
|---|---|
| Overview | [HTTP with JSON view models: What it is](../technologies/http-json-vm/README.md#what-it-is); the versions (Quarkus 3.32.4, htmx 4, hyperscript, hono/html, esbuild): pending: techniques/htmx-hono |
| Project structure | slice layout: [with Quarkus: What a slice consists of](../technologies/http-json-vm/quarkus.md#what-a-slice-consists-of) (`.ts` next to the Java web layer); `UiResponse`, `JTSPersonRouteName`, `HTMXConsts`, `HonoWebApiSharedConsts`: [with Quarkus](../technologies/http-json-vm/quarkus.md#the-hono-repos-variant); `watch.ts`, `hx-hono.js`, vendored libraries: pending: techniques/htmx-hono; the `home.html` leftover and Quarkus Dockerfiles: dropped, scaffold debris |
| Request pipeline | [What it is](../technologies/http-json-vm/README.md#what-it-is) (sequence), [The hono repo's variant](../technologies/http-json-vm/quarkus.md#the-hono-repos-variant); the browser half: pending: techniques/htmx-hono |
| The `hono` htmx extension, `render.ts` | pending: techniques/htmx-hono |
| First paint | [What it is](../technologies/http-json-vm/README.md#what-it-is) (first paint), [with Quarkus: The static shell](../technologies/http-json-vm/quarkus.md#the-static-shell) |
| TypeScript layer, Files | `routes.ts` `satisfies` and the `eventName` guard: [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript); the rest: pending: techniques/htmx-hono |
| Bundle shape (one file; hono/html inlined) | pending: techniques/htmx-hono |
| Java → TS generation | [Java is the source of truth](../technologies/http-json-vm/README.md#java-is-the-source-of-truth), [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript) (the Groovy variant); "add a route" steps: [Applying it to a new feature](../technologies/http-json-vm/README.md#applying-it-to-a-new-feature) |
| htmx / hyperscript choreography | event names: [Java is the source of truth](../technologies/http-json-vm/README.md#java-is-the-source-of-truth); `HX-Trigger` with detail, `HX-Redirect: /` (not `/uiroute/Page`): [with Quarkus: Actions](../technologies/http-json-vm/quarkus.md#actions), [Rules: Actions](../technologies/http-json-vm/README.md#actions); `<template hx-trigger>` re-fetch and hyperscript: pending: techniques/htmx-hono |
| Dev browser live-reload | [with Quarkus: Node in the Maven build](../technologies/http-json-vm/quarkus.md#node-in-the-maven-build) (the scheduler and reactive-routes dependencies); the mechanism (`JsBundleWatcher`, `DevReloadSSE`, `dev.js`, hard reload): pending: techniques/htmx-hono |
| Persistence (H2, Flyway, Datafaker seed 0) | dropped: person-demo specific; the deterministic seed the browser tests rely on: pending: techniques/e2e-testing |
| Key design decisions | [Trade-offs](../technologies/http-json-vm/README.md#trade-offs) (browser rendering, plain JDK, route name in the body), [What it is](../technologies/http-json-vm/README.md#what-it-is) (no SSR); one esbuild entry: pending: techniques/htmx-hono |

## development.md

| Section | Destination |
|---|---|
| Generate TS from Java (VM types) | [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript) (`process-classes`, not `compile`) |
| Component URLs (uiroute) vs REST-ish mutation endpoints | [Rules: Component routes](../technologies/http-json-vm/README.md#component-routes), [Actions](../technologies/http-json-vm/README.md#actions), [with Quarkus: The hono repo's variant](../technologies/http-json-vm/quarkus.md#the-hono-repos-variant) (the literal `PersonTable` path) |
| Browser bundle, Dev vs. production build | pending: techniques/htmx-hono |
| Live reload for the browser | as architecture.md, Dev browser live-reload |
| End-to-end tests | pending: techniques/e2e-testing |

## Other files

| Source | Destination |
|---|---|
| README.md, summary paragraph | [What it is](../technologies/http-json-vm/README.md#what-it-is) |
| README.md, Quarkus boilerplate (dev mode, packaging, native, Provided Code) | dropped: generic Quarkus text |
| VARIANT-COMPARISON.md | [Trade-offs](../technologies/http-json-vm/README.md#trade-offs) (the server- vs browser-rendered table) |
