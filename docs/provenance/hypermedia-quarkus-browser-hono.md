# svene/2026-09-03_hypermedia-quarkus-browser-hono @ 5b8da7f

The hono repo: a person-list demo that first ran Hono templates in the browser over `{route, vm}` envelopes. Its wire went into [HTTP with JSON view models](../technologies/http-json-vm/README.md). Its browser side went into the [htmx + Hono Technique](../techniques/htmx-hono/README.md). The person demo (people, their table and editor) is an illustration only.

## architecture.md

| Section | Destination |
|---|---|
| Overview | [HTTP with JSON view models: What it is](../technologies/http-json-vm/README.md#what-it-is); the versions (Quarkus 3.32.4, htmx 4, hyperscript, hono/html, esbuild): [htmx + Hono with Quarkus: The hono repo's variant](../techniques/htmx-hono/quarkus.md#the-hono-repos-variant) |
| Project structure | slice layout: [with Quarkus: What a slice consists of](../technologies/http-json-vm/quarkus.md#what-a-slice-consists-of) (`.ts` next to the Java web layer); `UiResponse`, `JTSPersonRouteName`, `HTMXConsts`, `HonoWebApiSharedConsts`: [with Quarkus](../technologies/http-json-vm/quarkus.md#the-hono-repos-variant); `watch.ts`, `hx-hono.js`, vendored libraries: [The hono repo's variant](../techniques/htmx-hono/quarkus.md#the-hono-repos-variant), [How it got here](../techniques/htmx-hono/README.md#how-it-got-here) (the leftover versions); the `home.html` leftover and Quarkus Dockerfiles: dropped, scaffold debris |
| Request pipeline | [What it is](../technologies/http-json-vm/README.md#what-it-is) (sequence), [The hono repo's variant](../technologies/http-json-vm/quarkus.md#the-hono-repos-variant); the browser half: [htmx + Hono: What it is](../techniques/htmx-hono/README.md#what-it-is) (the hook sequence) |
| The `hono` htmx extension, `render.ts` | [What it is](../techniques/htmx-hono/README.md#what-it-is), [Rules: The extension](../techniques/htmx-hono/README.md#the-extension) (global extensions, synchronous hooks, load order, the `ctx.fetch` alternative) |
| First paint | [What it is](../technologies/http-json-vm/README.md#what-it-is) (first paint), [with Quarkus: The static shell](../technologies/http-json-vm/quarkus.md#the-static-shell) |
| TypeScript layer, Files | `routes.ts` `satisfies` and the `eventName` guard: [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript); the rest: [What it is](../techniques/htmx-hono/README.md#what-it-is) (route table, `render`), [with Quarkus: Where the files are](../techniques/htmx-hono/quarkus.md#where-the-files-are), [The hono repo's variant](../techniques/htmx-hono/quarkus.md#the-hono-repos-variant) (its file list) |
| Bundle shape (one file; hono/html inlined) | [Rules: The bundle](../techniques/htmx-hono/README.md#the-bundle) (sizes, split by route, middle grounds, the separate-runtime option, minification, compression), [Trade-offs](../techniques/htmx-hono/README.md#trade-offs) |
| Java → TS generation | [Java is the source of truth](../technologies/http-json-vm/README.md#java-is-the-source-of-truth), [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript) (the Groovy variant); "add a route" steps: [Applying it to a new feature](../technologies/http-json-vm/README.md#applying-it-to-a-new-feature) |
| htmx / hyperscript choreography | event names: [Java is the source of truth](../technologies/http-json-vm/README.md#java-is-the-source-of-truth); `HX-Trigger` with detail, `HX-Redirect: /` (not `/uiroute/Page`): [with Quarkus: Actions](../technologies/http-json-vm/quarkus.md#actions), [Rules: Actions](../technologies/http-json-vm/README.md#actions); `<template hx-trigger>` re-fetch, hyperscript, `hx-on:click`, `click consume`: [Rules: Templates](../techniques/htmx-hono/README.md#templates) |
| Dev browser live-reload | [with Quarkus: Node in the Maven build](../technologies/http-json-vm/quarkus.md#node-in-the-maven-build) (the scheduler and reactive-routes dependencies); the mechanism: [The dev loop](../techniques/htmx-hono/README.md#the-dev-loop), [with Quarkus: Dev reload](../techniques/htmx-hono/quarkus.md#dev-reload); `dev.js`, hard reload: [The hono repo's variant](../techniques/htmx-hono/quarkus.md#the-hono-repos-variant) |
| Persistence (H2, Flyway, Datafaker seed 0) | dropped: person-demo specific; the deterministic seed the browser tests rely on: [End-to-end testing with Quarkus: Seed data](../techniques/e2e-testing/quarkus.md#seed-data) |
| Key design decisions | [Trade-offs](../technologies/http-json-vm/README.md#trade-offs) (browser rendering, plain JDK, route name in the body), [What it is](../technologies/http-json-vm/README.md#what-it-is) (no SSR); one esbuild entry: [Rules: The bundle](../techniques/htmx-hono/README.md#the-bundle), [Trade-offs](../techniques/htmx-hono/README.md#trade-offs) |

## development.md

| Section | Destination |
|---|---|
| Generate TS from Java (VM types) | [with Quarkus: Java to TypeScript](../technologies/http-json-vm/quarkus.md#java-to-typescript) (`process-classes`, not `compile`) |
| Component URLs (uiroute) vs REST-ish mutation endpoints | [Rules: Component routes](../technologies/http-json-vm/README.md#component-routes), [Actions](../technologies/http-json-vm/README.md#actions), [with Quarkus: The hono repo's variant](../technologies/http-json-vm/quarkus.md#the-hono-repos-variant) (the literal `PersonTable` path) |
| Browser bundle, Dev vs. production build | [with Quarkus: The bundle](../techniques/htmx-hono/quarkus.md#the-bundle), [The hono repo's variant](../techniques/htmx-hono/quarkus.md#the-hono-repos-variant) (`build:prod` before `mvn package`, no type check) |
| Live reload for the browser | as architecture.md, Dev browser live-reload |
| End-to-end tests | [End-to-end testing](../techniques/e2e-testing/README.md) (What it is, rule 14, How it got here: the jar mode, `gotoApp`, retries on CI), [with Quarkus](../techniques/e2e-testing/quarkus.md) (Seed data, The tta Scaffolder); `playwright/tests/main.spec.ts`: dropped: person-demo specific, not copied by the scaffolder |

## Other files

| Source | Destination |
|---|---|
| README.md, summary paragraph | [What it is](../technologies/http-json-vm/README.md#what-it-is) |
| README.md, Quarkus boilerplate (dev mode, packaging, native, Provided Code) | dropped: generic Quarkus text |
| package.json, watch.ts, tsconfig.json, `index.html`, `js/dev.js`, `js/main.js` (Alpine dark mode), the vendored libraries | [with Quarkus: The hono repo's variant](../techniques/htmx-hono/quarkus.md#the-hono-repos-variant); why the scaffolder dropped them: [How it got here](../techniques/htmx-hono/README.md#how-it-got-here) |
| the `*.ts` templates (`personpage.ts` … `personedit.ts`, `jtsperson.ts`) | patterns: [Rules: Templates](../techniques/htmx-hono/README.md#templates); the person markup itself: dropped, demo-specific |
| VARIANT-COMPARISON.md | [HTTP with JSON view models compared with server-rendered HTML](../technologies/http-json-vm/compared-with-server-html.md) (the server- vs browser-rendered table: fragments vs envelopes, the GraalVM context pool, the `303` first paint, GraalVM vs plain JDK) |
