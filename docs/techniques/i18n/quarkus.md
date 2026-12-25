# i18n with Quarkus

How Quarkus, Maven and the two UIs realise [i18n](README.md). The modules are those of [HTTP with JSON view models](../../technologies/http-json-vm/README.md): `inbound-http-json-vm` holds the templates in both UIs, and `ui-hono` is the [Front server](../../technologies/hono-quarkus/README.md) of Hono in front. [Jablona](#jablona-the-catalogs-in-the-system) has no TypeScript templates, so its files and its build differ.

The Scaffolder generates this since 1.14.0 ([svene/2026-11-29_tta-scaffolder#81](https://github.com/svene/2026-11-29_tta-scaffolder/issues/81)). Names and versions here are those of its projects.

## The files

| File | What it is |
|---|---|
| `inbound-http-json-vm/src/main/messages/<tag>.json` | the project's messages, in both UIs: the templates' texts, the Business rules' Problem types, overrides of validation messages. A new project gets `en.json` and a complete `de.json` |
| `ValidationMessages*.properties` | the messages of the project's own constraints, which the server needs for `detail` anyway |
| `cross/htmlrender/infra/i18n.ts` | what the templates import: `t`, `translate`, `formatNumber`, `formatDate`, with the User's language and its catalog; one version per UI |
| `cross/htmlrender/infra/translator.ts` | the four functions over one catalog, with `messageformat`; shared by both UIs |
| `cross/htmlrender/infra/language.ts` | the language function, `userLanguage(cookies, browser, offered)`; shared |
| `cross/htmlrender/infra/problem-text.ts` | `withText`, which adds `text` to problem details; shared, see [Problem details and the browser's checks](#problem-details-and-the-browsers-checks) |
| `catalogs.ts` | stage 2, the merge and its checks; in `inbound-http-json-vm`, used by both UIs' builds |
| `generated/types/message-codes.ts` | each code of `en.json` with its parameters' types |
| `target/i18n/<tag>.json` | stage 1's output: the validation messages as MessageFormat 2 |
| `/i18n/<tag>-<hash>.json` | htmx + Hono: the catalogs as served |
| `ui-hono/dist/i18n/<tag>.json` | Hono in front: the catalogs the Front server reads |

## The Maven build

`tta-i18n`, a Java-only module of the Shared libraries in [svene/2026-12-18_tta-libs](https://github.com/svene/2026-12-18_tta-libs) since 0.2.0 (the Scaffolder's projects use 0.4.0), has two command-line entry points ([its README](https://github.com/svene/2026-12-18_tta-libs/blob/v0.2.0/README.md#message-catalogs-tta-i18n) has the Maven configuration). `exec-maven-plugin` runs both, with `tta-i18n` as a **dependency of the plugin**, not of the module: it is a build tool, and must not land on the application's class path.

| Entry point | Runs in | Reads | Writes |
|---|---|---|---|
| Stage 1, `ValidationMessagesWriter` | the module that builds the catalogs: `inbound-http-json-vm` (htmx + Hono), `ui-hono` (Hono in front) | Hibernate Validator's and the project's `ValidationMessages*.properties`, from the module's class path; `src/main/messages`, only to see which languages the project offers and which codes it overrides | `target/i18n/<tag>.json` |
| Typed codes, `MessageCodesWriter` | `inbound-http-json-vm`, in both UIs | `src/main/messages/en.json` | `generated/types/message-codes.ts` |

`ui-hono` has Hibernate Validator on its class path through `inbound-http-json-vm`. Read from the class path, the version is always the one of the Quarkus BOM.

The typed codes are written in `process-classes`, before `typecheck`. With [OpenAPI](../../technologies/http-json-vm/openapi.md) `typecheck` runs in `generate-sources`, so they are written there, before it.

## Stage 1: Hibernate Validator's messages

For each language Hibernate Validator ships, stage 1 takes the language's bundle and puts the project's over it. English is the root bundle with `_en` over it; every other language keeps its gaps. It turns `{name}` into `{$name}` and the file suffix into a language tag (`pt_BR` → `pt-BR`; the root bundle is `en`). The root has to come first: `ValidationMessages_en.properties` is empty, so `en` on its own would have no messages.

Facts, for Hibernate Validator 9.1.5.Final: 57 messages in English and 26 more languages. German and French each lack 11 of the 57 codes, or 3 of 49 without `BitcoinAddress`, which is left out (below); Brazilian Portuguese lacks 45 of the 49. Stage 2 fills the gaps.

### Messages with EL

7 of the 57 messages use Expression Language, which only Hibernate Validator can evaluate. `tta-i18n` has a table of hand-written MessageFormat 2 messages for them, one per code and language, each with the source text it replaces:

| Codes | Message | The server also sends |
|---|---|---|
| `DecimalMin`, `DecimalMax` | a `.match` on `{$inclusive}` | |
| `LuhnCheck`, `Mod10Check`, `Mod11Check` | `{$validatedValue}` | `validatedValue`, the rejected value, on a violation only; it is no attribute of the constraint |
| `DurationMin`, `DurationMax` | `{$duration :duration}` | `duration`, ISO 8601 (`PT1H30M`), derived from the six unit attributes |

The server sends them since tta-libs 0.4.0, whose parameters are typed JSON values: numbers, booleans, text and lists.

`:duration` is a function of our own for MessageFormat 2, built on `Intl.DurationFormat`. That leaves out units of zero, so a duration of zero (`PT0S`, what `@DurationMin` without units sends) would be an empty text; `:duration` shows it as "0 sec", or "0 seconds" with `style=long` (since the Scaffolder 2.1.0, for Jablona tta-libs 0.8.0). A `.match` over six unit attributes would have far too many cases.

The table also corrects mistakes in Hibernate Validator's texts (Hungarian, Chinese, Arabic, Korean). The texts in `hu`, `zh`, `zh-TW`, `ar` and `ko`, and the duration messages in `az`, need a native speaker's review before a project offers those languages.

**The build fails** if, in a language the project offers, a source text no longer matches the table (after an upgrade), or a message uses EL the table does not know. Otherwise the user would see `${…}`. It holds for the project's own properties too, unless the project's JSON overrides the code. A project offers English and every language it has a message file for; `pt-BR.json` counts for `pt` too. In any other language the message is left out, with a warning.

Two known gaps: the Azerbaijani `Min` and `Max` are not in the table, so a project that offers `az` writes them in its `az.json`, and `BitcoinAddress` is left out, so the user sees the server's English text.

## Stage 2: the project's merge script

`inbound-http-json-vm/catalogs.ts`, one for both UIs, merges `src/main/messages/<tag>.json` over stage 1's files, fills the gaps with English and [checks the messages](README.md#generating-the-catalogs). Without Validation there is no Hibernate Validator and no stage 1, and it works from the JSON files alone ([svene/2026-11-29_tta-scaffolder#83](https://github.com/svene/2026-11-29_tta-scaffolder/issues/83)).

| | htmx + Hono | Hono in front |
|---|---|---|
| Where | an esbuild plugin in [`bundle.mjs`](../htmx-hono/quarkus.md#the-bundle) with a virtual module, `virtual:i18n` | `ui-hono`'s `scripts/build.ts`, and `src/dev.ts` in dev mode |
| Result | the manifest and English inside the bundle, every other language as a hashed file | `dist/i18n/<tag>.json`; the tags are compiled in as `__I18N_TAGS__` |
| The project's JSON | in the same module | read in place from `inbound-http-json-vm`, as source, like the templates |

`ui-hono` reads no output of the other module's `target/`; it runs stage 1 itself.

The check for unused codes looks for each code of `en.json` as a quoted string in the TypeScript and Java sources. A Problem type is built from a base URI and a slug, so for a code that is an absolute URI it looks for the last path segment: `"table-not-occupied"`.

## The MessageFormat library

[`messageformat`](https://github.com/messageformat/messageformat) 4.1.0, about 8 kB gzip, in both runtimes. `i18n.ts` parses a message on first use and caches it:

```ts
new MessageFormat(tag, source, {functions: DraftFunctions, bidiIsolation: "none"})
```

- **`DraftFunctions`**: `:datetime`, `:date` and `:time` are draft functions in 4.1.0 and fail without it. Seconds are `:time precision=second`.
- **`bidiIsolation: "none"`**: otherwise each parameter is wrapped in the invisible marks U+2068 and U+2069, which break text matching in tests and text the user copies.

The types in `message-codes.ts` come from the annotations in the English message:

| In the message | Type of the parameter |
|---|---|
| `:number`, `:integer` | `number` |
| `:datetime`, `:date`, `:time`, `:duration` | `string`, ISO |
| none | `string \| number` |

Validation codes are not in it, since they only ever reach `translate`. The Page titles are: the title in `UiPage`, or in `pages.ts` with OpenAPI, is a code, and the generated Page table is checked against the codes with `satisfies`.

## htmx + Hono: the catalog in the browser

```mermaid
sequenceDiagram
    participant B as bundle
    participant S as Quarkus
    Note over B: parsed: choose the User's language,<br/>look up its file in the manifest
    B->>S: GET /i18n/de-HASH.json
    B->>S: GET /uiroute/ReservationPage
    S-->>B: catalog (immutable)
    Note over B: Menu, switcher and title filled, htmx.process
    S-->>B: {route, vm}
    Note over B: the answer waits for the catalog, then renders
```

- **Start**: the bundle starts the fetch as soon as it is parsed. An English user fetches nothing.
- **Waiting**: an override of `ctx.fetch` in `htmx_config_request`, htmx's documented way, holds each answer back until the catalog is there. The translation of problem details waits the same way. The Menu, the switcher and the title are filled once the catalog is there, followed by `htmx.process`. `<html lang>` is set at startup.
- **Caching**: `BundleCaching` covers the pattern `/i18n/[A-Za-z-]+-[A-Z0-9]+\.json` too: `Cache-Control: public, immutable, max-age=31536000`, only on `200`, `206` and `304`.
- **Version skew**: the manifest is compiled into the bundle, so a changed catalog changes the [Bundle version](../../../GLOSSARY.md#ui), and the [reload on a mismatch](../htmx-hono/README.md#version-skew) covers catalogs without a header of their own.
- **Rolling deploys**: a page with the old bundle may ask a new server for a catalog that is gone. Keep older files served for a while, or use sticky sessions. Otherwise the user sees English until the reload.
- **A failed fetch** (a `404`, the network): English, one warning in the console, no reload.

Rejected:

| Rejected | Because |
|---|---|
| every catalog in the bundle | every user downloads every language |
| one bundle per language | the static shell cannot choose, and there would be a Bundle version per language |
| holding back htmx's startup | it takes over htmx's own start |
| a preload link in the shell | the shell knows neither the language nor the hash |

## Hono in front: the catalogs on the Front server

- `main.ts` reads all catalogs at startup. If one is missing or unreadable, the Front server does not start.
- It hands them to the templates' module with `useCatalogs(catalogs, requestLanguage)`, where `requestLanguage` finds the language of the current request. Why it is injected: [two copies of hono](../../technologies/hono-quarkus/README.md#two-copies-of-hono).
- The browser gets no catalog, only [the few finished texts](../../technologies/hono-quarkus/README.md#the-browsers-own-texts) it needs when the server cannot answer.
- Catalogs and templates are one build, so there is no version skew.

Rejected: fetching the catalogs from the system at runtime. That is an extra dependency and a startup order, with nothing gained.

## Jablona: the catalogs in the system

With [Jablona](../jablona/README.md) the templates are Java, and so is the translation. Two parts of [tta-libs](https://github.com/svene/2026-12-18_tta-libs) 0.5.0 do it:

- **`JavaMessagesWriter`** in `tta-i18n` runs in the build. It takes the place of `MessageCodesWriter` and of [stage 2](#stage-2-the-projects-merge-script): it checks the catalogs and writes `Msg.java`, a method per Message code of `en.json`.
- **`tta-i18n-runtime`** is a dependency of `inbound-http-json-vm`. It chooses the User's language, looks up and formats the texts, and adds `text` to problem details. It brings ICU4J, 15 MB.

```java
Msg.orderListSent(Msg.item(line.item()), Msg.quantity(line.quantity()))   // {$quantity :integer}× {$item}
Texts.formatNumber(line.table())
Texts.translate(code, params, english)                                    // a code that comes as data
```

- **Each parameter name has a type of its own**, so a swapped, missing or extra parameter does not compile. The wrong value under the right name, `Msg.quantity(line.table())`, still does.
- **The catalogs are resources**: `src/main/resources/messages/<tag>.json` for the project's, and stage 1's output as `validation-messages/<tag>.json`. Gaps are filled at run time: project, validation messages, English.
- **Both generators run in `generate-sources`**, stage 1 first, since `Msg` has to be there before the compiler. The Maven configuration is in the [README of tta-libs](https://github.com/svene/2026-12-18_tta-libs#message-codes-in-java).
- **Everything happens inside `Texts.in(language, …)`**, which the [filter pair](../jablona/quarkus.md#i18n) calls. Outside it, `Msg` and `Texts` throw.
- **`ProblemTexts.withTexts`** takes and returns a `Map`, so the project converts its problem details with Jackson first.
- **Missing parameters and codes** behave as [in the browser](README.md#the-message-catalog), with the warning in the server's log.
- **Dates and times** are in the time zone of the system's process.
- **The texts are those of the TypeScript library.** The tests of `tta-i18n-runtime` compare more than 14,000 recorded ones, on the JVM and most of them in a native image.

## Problem details and the browser's checks

`withText(body, translate)` in `problem-text.ts` adds `text` to an `application/problem+json` body: to each violation with a `code`, `translate(code, params, detail)`; to a problem of the application's own types, `translate(type, problem, detail ?? title)`, the problem's members being the parameters. `about:blank` and a body that is no JSON object stay as they are. It takes `translate` as a parameter, so a unit test passes a translator of its own.

| | htmx + Hono | Hono in front |
|---|---|---|
| Where | the `hono` extension, on a form's problem details, before Form problems' hook | the Front server's pass-through, `withProblemText` in `server.ts` |
| When | after `catalogLoaded`, as for rendering | per request, in the request's language |
| What else changes | nothing | the upstream's `Content-Length` is dropped, since the body is longer; Node sends it chunked |

With Validation, `attrs(vm.constraints.x, vm.messages.x)` in `infra/attrs.ts` writes the Field constraints and, for each validity state in `messages`, `data-validity-<state in kebab case>`: `data-validity-value-missing`, `data-validity-range-underflow`. The text is `translate(code, params, "")`, so a code without a message writes nothing. `form-problems.ts` listens for `invalid` on the document in the capture phase (it does not bubble), takes the first state the field is in that has an attribute, reads it through `dataset` (`validityValueMissing`) and sets it with `setCustomValidity`. The next `input` clears it, or sets the text of the state the field is in then ([why](../../technologies/http-json-vm/validation.md#the-extension)). A field that already has a custom message, the server's, keeps it.

## Dev mode

- **The JSON files** are `watchFiles` of the esbuild plugin: a changed message rewrites the bundle and the shell, and [`DevReload`](../htmx-hono/quarkus.md#dev-reload) reloads the page. With Hono in front, the `dev` script's `--include` covers `src/main/messages`, and it reads the sources directly.
- **A changed `ValidationMessages*.properties` needs a Maven build of the module**, since Quarkus dev mode runs no `exec-maven-plugin` executions. It is rare (custom constraints only), so there is no watcher for it.

## Testing

- `test/i18n.test.ts` in `inbound-http-json-vm` covers the language function, `t`, `translate` and `withText`, the latter with the real `en.json` and `de.json`. A `test` script runs it with `tsx --test`, and Maven runs the script after `typecheck`.
- With Hono in front, `test/i18n.test.ts` in `ui-hono` covers `useCatalogs`, and a template's unit test sets the language itself: `useCatalogs(catalogs, () => ({language: "en", formatTag: "en"}))`.
- `server.test.ts` in `ui-hono` covers [the Front server's part](README.md#testing), `text` in problem details included.
- With Validation, `test/validation-messages.test.ts` reads stage 1's output in the module that builds the catalogs and checks one message per kind of EL rewrite: `DecimalMin`'s `.match`, `LuhnCheck`'s `{$validatedValue}`, `DurationMin`'s `:duration`.
- `language.spec.ts` in `e2e-playwright` uses `de`. A project that deletes `de.json` deletes or changes it.
- The catalog's `Cache-Control` header is checked against the booted system.
- Stage 1 and the EL table are tested in `tta-libs`, stage 2's checks in the Scaffolder's CI.

## Sources

- [svene/2026-12-18_tta-libs](https://github.com/svene/2026-12-18_tta-libs) 0.2.0: `tta-i18n`, and [its issue 2](https://github.com/svene/2026-12-18_tta-libs/issues/2).
- [Generating the catalogs](https://github.com/svene/2026-12-06_tta/issues/75), [how a page gets its catalog](https://github.com/svene/2026-12-06_tta/issues/74), [text in templates](https://github.com/svene/2026-12-06_tta/issues/76), [the browser's own texts and the two copies of hono](https://github.com/svene/2026-12-06_tta/issues/62#issuecomment-7861904831), [Bean Validation's messages](https://github.com/svene/2026-12-06_tta/issues/71).
- The Scaffolder's projects: 1.14.0, [svene/2026-11-29_tta-scaffolder#82 to #87](https://github.com/svene/2026-11-29_tta-scaffolder/issues/81), with tta-libs 0.4.0.
- The prototype's [FINDINGS.md](https://github.com/svene/2026-12-06_tta/blob/prototype/i18n/prototypes/i18n/FINDINGS.md): Scaffolder 1.11.0, Quarkus 3.40.2.1, Java 25, Hibernate Validator 9.1.5.Final, htmx 4.0.2, Hono 5.0.1, `messageformat` 4.1.0, Playwright 1.66. Both UIs passed `./mvnw verify` and their Playwright suites (htmx + Hono 53 passed and 1 skipped, Hono in front 46 and 1).
