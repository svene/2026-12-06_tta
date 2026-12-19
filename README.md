# Triptych architecture (TTA)

The Triptych architecture is a variant of hexagonal architecture, drawn as three panels: inbound adapters | core | outbound adapters. Its parts are named by role: Receiver, Handler, SPI, Service. This repo is the single place that defines it, together with the Technologies and Techniques that fit into it. Terms: [GLOSSARY.md](GLOSSARY.md).

## Where to start

| You want to | Read |
|---|---|
| understand the architecture | [The architecture](docs/architecture/README.md) |
| build it with Quarkus and Maven | [Quarkus + Maven](docs/architecture/quarkus-maven.md) |
| map it to hexagonal terms you know | [Coming from hexagonal](docs/architecture/coming-from-hexagonal.md) |
| add a wire (HTTP, Kafka, …) | [Technologies](docs/technologies/README.md) |
| adopt a way of building (validation, virtual threads, htmx + Hono, end-to-end tests, OpenAPI, i18n) | [Techniques](docs/techniques/README.md) |
| know why a choice was made | [Decisions](docs/adr/README.md) |

Each Technology and Technique has a concept page, stated technology-neutral, and a page on how Quarkus and Maven realise it. Examples come from a supermarket demo; it illustrates the rules and is never their subject.

## Where it comes from

TTA was worked out in demo projects, turned into agent skills, and then into a generator. Each of those kept its own copy of the rules; this repo now holds them, and the others link here.

```mermaid
flowchart LR
  demos["Demo projects<br/>(supermarket, naming demo, hono repo)"] --> skills["Technique skills"]
  skills --> scaffolder["tta Scaffolder"]
  demos -. rules and background .-> tta["this repo"]
  skills -. rules .-> tta
  scaffolder -. realisation .-> tta
```

| Repo | Role now |
|---|---|
| [svene/2026-11-29_tta-scaffolder](https://github.com/svene/2026-11-29_tta-scaffolder) | the [tta Scaffolder](GLOSSARY.md#tooling): creates a new TTA project with Quarkus and Maven; the only copy of each Technique's code |
| [svene/2026-11-17_ai-skills](https://github.com/svene/2026-11-17_ai-skills) | the [Technique skills](GLOSSARY.md#tooling) (plugin `tta`): add a Technology or Technique to an existing project from the Scaffolder's patch, and run conformance checks |
| [svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech) | the supermarket demo: one module per Technology, Kafka, validation, virtual threads, Playwright |
| [svene/2026-07-03_quarkus_triptych-architecture-demo-sm](https://github.com/svene/2026-07-03_quarkus_triptych-architecture-demo-sm) | the naming demo: the single-module variant and the hexagonal → Triptych names |
| [svene/2026-09-03_hypermedia-quarkus-browser-hono](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono) | the hono repo: htmx + Hono templates in the browser, and its Playwright tests |
| [svene/2026-09-05_hypermedia-htmx-umbrella-project](https://github.com/svene/2026-09-05_hypermedia-htmx-umbrella-project) | other hypermedia approaches, not yet TTA Techniques: [htmx + Hono: Other hypermedia approaches](docs/techniques/htmx-hono/README.md#other-hypermedia-approaches) |

What came from which repo, and what was dropped and why: [Provenance](docs/provenance/README.md). What is still to do, here and in the other repos: [FOLLOW-UPS.md](FOLLOW-UPS.md), which links the GitHub issues; what is done: [HISTORY.md](HISTORY.md).

## Contributing

How to write here (vocabulary, placement, page outline, provenance, diagrams): [AGENTS.md](AGENTS.md).

What a piece of work cost in Claude Code (weighted tokens, model calls, compactions), for example one Scaffolder issue: `scripts/session-cost.py ~/.claude/projects/<project> <session-id>...`
