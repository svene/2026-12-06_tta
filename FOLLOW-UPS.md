# Follow-ups

What is still to do, here and in the other repos that must change because of this one. Each item is a GitHub issue; an open decision becomes a wayfinder map (see [docs/agents/issue-tracker.md](docs/agents/issue-tracker.md)). This file only links them. Done items move to [HISTORY.md](HISTORY.md).

## Tracking issues for the ADRs

One checkbox per item of the other repos. A session working in that repo makes the change and reports its commit; the coordinating session in this repo ticks the box.

- [#4](https://github.com/svene/2026-12-06_tta/issues/4): the OpenAPI Technique ([ADR 0004](docs/adr/0004-spec-first-openapi.md)).
- [#5](https://github.com/svene/2026-12-06_tta/issues/5): form errors as problem details ([ADR 0005](docs/adr/0005-form-errors-are-problem-details.md)).

## Other issues

- [#8](https://github.com/svene/2026-12-06_tta/issues/8): skill changes for svene/2026-11-17_ai-skills, batched: adapted once, after the Scaffolder work of several topics.
- [#10](https://github.com/svene/2026-12-06_tta/issues/10): adapt svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech to validation and problem details, once the validation topic here is stable.
- [svene/2026-11-29_tta-scaffolder#70](https://github.com/svene/2026-11-29_tta-scaffolder/issues/70): migrate the generated projects to Quarkus 4. Quarkus 4 brings Jackson 3, so the JSON error mapping compiles against only one Jackson; supporting Quarkus 3 and 4 from one code base was dropped (#23).
- [svene/2026-11-29_tta-scaffolder#77](https://github.com/svene/2026-11-29_tta-scaffolder/issues/77): native image, the Kafka and Avro states not tried. Left over from scaffolder#72.
- [svene/2026-11-29_tta-scaffolder#79](https://github.com/svene/2026-11-29_tta-scaffolder/issues/79): `quarkus:dev`, a new class with constraints in core breaks the live reload.
- [svene/2026-11-29_tta-scaffolder#129](https://github.com/svene/2026-11-29_tta-scaffolder/issues/129): Hono behind, the route table is a cross slice that uses both feature slices.
- [svene/2026-11-29_tta-scaffolder#130](https://github.com/svene/2026-11-29_tta-scaffolder/issues/130): the browser bundle as a published library, so that a project with Jablona needs no Node. Not decided.
- [svene/2026-11-29_tta-scaffolder#131](https://github.com/svene/2026-11-29_tta-scaffolder/issues/131): two flaws of the generated project, a duration of zero and `must be a number` in German pages.
- [svene/jablona#1](https://github.com/svene/jablona/issues/1) and [#2](https://github.com/svene/jablona/issues/2): tests cannot get at a parsed template; the IntelliJ plugin is a prototype.
- [svene/2026-12-18_tta-libs#13](https://github.com/svene/2026-12-18_tta-libs/issues/13): publish tta-libs 0.7.0 on Maven Central, from 2027-01-01. Until then a project of the Scaffolder 2.0.0 builds only where 0.7.0 is installed locally.

## Open topics in this repo

- [#12](https://github.com/svene/2026-12-06_tta/issues/12): server-rendered approaches as Techniques; parked until a project needs one.
- [#40](https://github.com/svene/2026-12-06_tta/issues/40): a TTA demo app (a new repo, later): a validation page (the cases the Scaffolder's Frontend demo leaves behind) and server push pages, the approaches and subtleties side by side.
