# svene/2026-11-17_ai-skills @ 544d9fe

The skills keep how to apply and check TTA; this repo takes the definition. Facts that only steer an agent (confirm, never commit, report) stay in the skills and are not listed.

## plugins/tta/skills/triptych/

| Section | Destination |
|---|---|
| SKILL.md: The architecture (modules, packages, roles, renaming, rules, tests) | [architecture](../architecture/README.md), [Quarkus + Maven](../architecture/quarkus-maven.md), [coming from hexagonal](../architecture/coming-from-hexagonal.md). "A Handler calls … never another Handler": refined here to "never one in a feature slice" (see [FOLLOW-UPS](../../FOLLOW-UPS.md)) |
| SKILL.md: Feature slices | [Quarkus + Maven: Adding a feature](../architecture/quarkus-maven.md#adding-a-feature) |
| SKILL.md: Inputs, Precondition, A new Technology module | stay in the skill (scaffolder workflow) |
| references/technology-module.md | [Quarkus + Maven: Adding a Technology module](../architecture/quarkus-maven.md#adding-a-technology-module) |
| references/conformance-check.md | its checks: [architecture: Rules](../architecture/README.md#rules), [Quarkus + Maven](../architecture/quarkus-maven.md); the procedure stays in the skill |

## Not yet covered

GLOSSARY.md, kafka/, htmx-hono/, validation/, playwright/: pending, with their Technologies and Techniques.
