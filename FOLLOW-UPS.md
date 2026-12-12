# Follow-ups

What is still to do, here and in the other repos that must change because of this one. Each item is a GitHub issue; an open decision becomes a wayfinder map (see [docs/agents/issue-tracker.md](docs/agents/issue-tracker.md)). This file only links them. Done items move to [HISTORY.md](HISTORY.md).

## Tracking issues for the ADRs

One checkbox per item of the other repos. A session working in that repo makes the change and reports its commit; the coordinating session in this repo ticks the box.

- [#3](https://github.com/svene/2026-12-06_tta/issues/3): problem details for HTTP errors ([ADR 0003](docs/adr/0003-http-errors-are-problem-details.md)).
- [#4](https://github.com/svene/2026-12-06_tta/issues/4): the OpenAPI Technique ([ADR 0004](docs/adr/0004-spec-first-openapi.md)).
- [#5](https://github.com/svene/2026-12-06_tta/issues/5): form errors as problem details ([ADR 0005](docs/adr/0005-form-errors-are-problem-details.md)).

## Other issues

- [#8](https://github.com/svene/2026-12-06_tta/issues/8): skill changes for svene/2026-11-17_ai-skills, batched: adapted once, after the Scaffolder work of several topics.
- [#9](https://github.com/svene/2026-12-06_tta/issues/9): hono-in-front, a Kubernetes example with two containers in one pod (svene/2026-11-29_tta-scaffolder).
- [#10](https://github.com/svene/2026-12-06_tta/issues/10): adapt svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech to validation and problem details, once the validation topic here is stable.
- [svene/2026-11-29_tta-scaffolder#24](https://github.com/svene/2026-11-29_tta-scaffolder/issues/24): generated Contracts in their feature slice with the two slice rules, and an Avro channel (DLQ reasons, outbound schema registration), from the map Contracts beyond HTTP.
- svene/2026-09-03_hypermedia-quarkus-browser-hono: its boxes in [#3](https://github.com/svene/2026-12-06_tta/issues/3) and [#5](https://github.com/svene/2026-12-06_tta/issues/5); the detail is in [a comment on #3](https://github.com/svene/2026-12-06_tta/issues/3#issuecomment-7648768437).

## Open topics in this repo

- [#11](https://github.com/svene/2026-12-06_tta/issues/11): validation, next steps (localised messages, the Technique's name, code generation for the Domain-value boilerplate); to chart as a wayfinder map when the validation work starts.
- [#12](https://github.com/svene/2026-12-06_tta/issues/12): server-rendered approaches as Techniques; parked until a project needs one.
- [#36](https://github.com/svene/2026-12-06_tta/issues/36): write up the decisions of the map Contracts beyond HTTP: a new ADR for Contracts in the feature slice, the two slice rules, the generation rule, the OpenAPI and Kafka docs.
- [htmx-hono navigation and version skew](https://github.com/svene/2026-12-06_tta/issues/18) (wayfinder map): Page URLs for back/forward, reload and bookmarks, and an old bundle meeting a new server; low priority.
- [Server push](https://github.com/svene/2026-12-06_tta/issues/22) (wayfinder map): the guide's "Still to find out" answered, one way to push (or one per case) chosen, and the Scaffolder's SSE gaps fixed against it.
