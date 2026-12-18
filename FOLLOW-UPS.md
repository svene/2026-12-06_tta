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
- [svene/2026-12-18_tta-libs#1](https://github.com/svene/2026-12-18_tta-libs/issues/1): the first release of the Shared libraries `tta-validation`, `tta-validation-processor` and `tta-http` (map #55).
- [svene/2026-11-29_tta-scaffolder#75](https://github.com/svene/2026-11-29_tta-scaffolder/issues/75): Domain values from the tta-libs annotation processor, Problem details from `tta-http`, no `lib-http`; blocked by tta-libs#1 (map #55).
- [svene/2026-11-29_tta-scaffolder#76](https://github.com/svene/2026-11-29_tta-scaffolder/issues/76): Message codes on violations and on the View model's Field constraints; the browser side after #62 (map #55).
- [svene/2026-11-29_tta-scaffolder#72](https://github.com/svene/2026-11-29_tta-scaffolder/issues/72): in a native image every record inside a `Response` serializes as `{}` (bookings, problem details, the json-vm envelopes), in every state; it also decides whether native is supported and checked. Left over from #71.

## Open topics in this repo

- [#67](https://github.com/svene/2026-12-06_tta/issues/67): write up validation, next steps (map #55): Message codes, Hand-written validation, Domain values generated from a Shared library, two ADRs.
- [#62](https://github.com/svene/2026-12-06_tta/issues/62), a wayfinder map: an i18n Technique, Message codes translated in the browser from a Message catalog; validation is its first user (decided in #56).
- [#12](https://github.com/svene/2026-12-06_tta/issues/12): server-rendered approaches as Techniques; parked until a project needs one.
- [#40](https://github.com/svene/2026-12-06_tta/issues/40): a TTA demo app (a new repo, later): a validation page (the cases the Scaffolder's Frontend demo leaves behind) and server push pages, the approaches and subtleties side by side.
