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
- [svene/2026-11-29_tta-scaffolder#71](https://github.com/svene/2026-11-29_tta-scaffolder/issues/71): validation fails in a native image (HV000064 for every constraint) in every `--validation` project; found while prototyping #58.

## Open topics in this repo

- [#55](https://github.com/svene/2026-12-06_tta/issues/55), a wayfinder map: validation, next steps (localised messages, the Technique's name, code generation for the Domain-value boilerplate, an ADR). Charted from #11.
- [#62](https://github.com/svene/2026-12-06_tta/issues/62): an i18n Technique, Message codes translated in the browser from a Message catalog; validation is its first user (decided in #56).
- [#12](https://github.com/svene/2026-12-06_tta/issues/12): server-rendered approaches as Techniques; parked until a project needs one.
- [#40](https://github.com/svene/2026-12-06_tta/issues/40): a TTA demo app (a new repo, later): a validation page (the cases the Scaffolder's Frontend demo leaves behind) and server push pages, the approaches and subtleties side by side.
