# AGENTS.md

This repo defines the Triptych architecture (TTA) and the Technologies and Techniques that fit into it. It holds documentation only, apart from `scripts/`.

- **Vocabulary**: write in the terms of [GLOSSARY.md](GLOSSARY.md). A new or changed term goes into the glossary in the same change.
- **Placement**: a Technique's general rules live in `docs/techniques/<technique>/`. Its rules for one Technology live in `docs/technologies/<technology>/` and link back to the Technique.
- **Technique docs** follow one outline: What it is → Where it sits in TTA → Rules → Applying it to a new feature → Testing → Trade-offs → Sources. Technology docs use the same outline where a heading fits.
- **Provenance**: material imported from another repo gets a row in `docs/provenance/<repo>.md` (source section → destination or "dropped: <reason>", pinned commit). Keep every source fact, or record why it was dropped.
- **Examples**: state concepts technology-neutral first, then how Quarkus + Maven realise them. The supermarket demo is an illustration, never the subject.
- **Decisions**: a hard-to-reverse, surprising trade-off gets an ADR in `docs/adr/`.
- **Diagrams**: Mermaid.
- **Follow-ups**: work still to do, here or in other repos that must change because of this one, is a GitHub issue; an open decision is a wayfinder map. [FOLLOW-UPS.md](FOLLOW-UPS.md) links them and holds only what is still to do. When an item is done, record it in [HISTORY.md](HISTORY.md). An item leaves FOLLOW-UPS.md only once its text is in an issue or map, with no fact lost.

## Agent skills

### Issue tracker

Issues live in GitHub Issues of svene/2026-12-06_tta, through the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

The five default labels: needs-triage, needs-info, ready-for-agent, ready-for-human, wontfix. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.
