# Java templates may render in the system, with Jablona

A project that wants server-rendered HTML without a second process may write its templates in Java, with [Jablona](../techniques/jablona/README.md): Java plus the expression `` html`…${…}…` ``, translated to a class in the build. It is one more approach beside [htmx + Hono](../techniques/htmx-hono/README.md), [Hono in front](0006-hono-in-front.md) and [Hono behind](0012-hono-behind.md), not a new default ([Choosing a UI approach](../techniques/choosing-a-ui.md)). Decided on 2026-12-23 in [#93](https://github.com/svene/2026-12-06_tta/issues/93#issuecomment-7982795574).

[ADR 0006](0006-hono-in-front.md) rejected a Java template engine because "the templates are no longer TypeScript, and the system answers HTML". The first still holds, and is what a project chooses here. The second does not: with the filter pair of ADR 0012 **the same URL answers HTML or JSON**, so the Receivers, their [Envelopes](../../GLOSSARY.md#ui) and their wire tests stay as they are. A prototype confirmed it by replacing the Render server of a generated project: the browser got the same answers. The Scaffolder generates it since 2.0.0, with `--ui jablona` ([svene/2026-11-29_tta-scaffolder#109](https://github.com/svene/2026-11-29_tta-scaffolder/issues/109)).

**The system's server now translates**, which it does in no other approach. [ADR 0010](0010-message-codes-translated-where-templates-run.md) is kept, since it says that text is made where the templates run. Only rendering knows a language; Receivers, View models and the core still carry codes and data.

What it buys, compared with Hono behind:

- one process on a plain JDK, with no Node in production and no failure between two processes;
- one compiler for a template, its View model and its texts, and architecture tests that see the templates.

What it costs:

- **We maintain a template engine**, its build plugin and its editor support, which is a prototype. This is the hardest part to undo.
- **ICU4J, 15 MB, with i18n.** Its MessageFormat 2 is a technology preview, and alone it gave only 9,080 of 13,936 texts as the TypeScript library does. `tta-i18n-runtime` adds the missing functions, and its tests compare the texts with recorded ones, so an update that changes a text is noticed.
- A template that never ends does so inside the system.
- The templates move to the browser or a Hono server only by rewriting every `${…}`.

Undoing it in one project means rewriting its templates for another approach. The View models, the Envelopes and the browser's side stay.

## Considered options

- **Qute.** Mature and part of Quarkus, but its expressions and tags are a language of their own, which we did not want.
- **JTE.** Compiled and typed like Jablona, and maintained by others. It was not compared in a prototype. Jablona was chosen for its style: nested templates in place, as in Hono. A project may still take JTE; it is not a Technique yet.
- **HTML as Java method calls** (j2html, kotlinx.html). No translation step, but the markup is no longer HTML that can be read, copied and highlighted.
- **Java's own string templates.** A preview feature that was withdrawn; the JDK has none.
- **Receivers that return HTML**, which Jablona's Quarkus extension allows. The JSON of a page or component would be gone, and with it the wire tests.
- **A formatter of our own on the JDK's locale data** instead of ICU4J. It would save the 15 MB, but the JDK's plural rules are not a public API.
- **Jablona as part of [tta-libs](https://github.com/svene/2026-12-18_tta-libs).** It does not depend on TTA, and it has its own Maven plugin and Quarkus extension, so it has its own repo and releases.
