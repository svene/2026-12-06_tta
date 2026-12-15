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
- [svene/2026-11-29_tta-scaffolder#32](https://github.com/svene/2026-11-29_tta-scaffolder/issues/32): planted faults stored as edits instead of file copies; the full matrix runs only in CI. First in the order of the Scaffolder work, which continues with the next three items.
- [svene/2026-11-29_tta-scaffolder#33](https://github.com/svene/2026-11-29_tta-scaffolder/issues/33): Java 25 only, for generated projects and the Scaffolder itself.
- [svene/2026-11-29_tta-scaffolder#34](https://github.com/svene/2026-11-29_tta-scaffolder/issues/34): virtual threads always on in generated projects.
- [svene/2026-11-29_tta-scaffolder#29](https://github.com/svene/2026-11-29_tta-scaffolder/issues/29): server push, the UI-event channel with every UI, a pending reservation confirmed in the background, dev reload on the channel, from the map Server push. Four PRs: [#35](https://github.com/svene/2026-11-29_tta-scaffolder/issues/35) the channel, then [#36](https://github.com/svene/2026-11-29_tta-scaffolder/issues/36) pending reservations, [#37](https://github.com/svene/2026-11-29_tta-scaffolder/issues/37) orders and the other pages, [#38](https://github.com/svene/2026-11-29_tta-scaffolder/issues/38) dev reload.
- [svene/2026-11-29_tta-scaffolder#27](https://github.com/svene/2026-11-29_tta-scaffolder/issues/27): htmx-hono Page URLs, the Menu as links (both UIs) and the version-skew reload, from the map htmx-hono navigation and version skew; low priority.
- svene/2026-09-03_hypermedia-quarkus-browser-hono: its boxes in [#3](https://github.com/svene/2026-12-06_tta/issues/3) and [#5](https://github.com/svene/2026-12-06_tta/issues/5); the detail is in [a comment on #3](https://github.com/svene/2026-12-06_tta/issues/3#issuecomment-7648768437).

## Open topics in this repo

- [#11](https://github.com/svene/2026-12-06_tta/issues/11): validation, next steps (localised messages, the Technique's name, code generation for the Domain-value boilerplate); to chart as a wayfinder map when the validation work starts.
- [#12](https://github.com/svene/2026-12-06_tta/issues/12): server-rendered approaches as Techniques; parked until a project needs one.
- [#28](https://github.com/svene/2026-12-06_tta/issues/28): SSE through the Front server in a real cluster, a check that can reopen the delivery rule; waits for #9.
- [#40](https://github.com/svene/2026-12-06_tta/issues/40): a TTA demo app (a new repo, later): a validation page (the cases the Scaffolder's Frontend demo leaves behind) and server push pages, the approaches and subtleties side by side.
- [#43](https://github.com/svene/2026-12-06_tta/issues/43): [scripts/session-cost.py](scripts/session-cost.py) measures what a Scaffolder issue costs (tokens, model calls, compactions); still to do: the figures of svene/2026-11-29_tta-scaffolder#32 as a comment there, to compare with svene/2026-11-29_tta-scaffolder#30.
- [#44](https://github.com/svene/2026-12-06_tta/issues/44): session settings for the Scaffolder, without unused connectors and skills; measured first, applied once approved.
