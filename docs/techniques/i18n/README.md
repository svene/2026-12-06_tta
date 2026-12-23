# i18n: the UI in the user's language

A [Technique](../../../GLOSSARY.md#the-architecture) for the UIs built on [HTTP with JSON view models](../../technologies/http-json-vm/README.md): [htmx + Hono](../htmx-hono/README.md) and [Hono in front](../hono-in-front/README.md). Every text a user reads, the messages of [Validation](../validation/README.md) included, is named by a [Message code](../../../GLOSSARY.md#messages) and looked up in a [Message catalog](../../../GLOSSARY.md#messages) where the templates run. The system's server translates only if the templates run there, with [Jablona](../jablona/README.md).

How Quarkus, Maven and the two UIs realise it: [i18n with Quarkus](quarkus.md).

> [!NOTE]
> The tta Scaffolder generates this since 1.14.0, in both UIs ([svene/2026-11-29_tta-scaffolder#81](https://github.com/svene/2026-11-29_tta-scaffolder/issues/81)), with `tta-i18n` from [svene/2026-12-18_tta-libs](https://github.com/svene/2026-12-18_tta-libs) 0.4.0. The rules come from a [prototype](#sources) of both UIs; the translated problem details, which it did not cover, from the Scaffolder.

## What it is

The system's server sends codes and data; the place that renders the HTML turns them into text.

| | htmx + Hono | Hono in front |
|---|---|---|
| Templates run, and text is translated | in the browser | on the Front server |
| The catalog | one hashed file per language, fetched by the bundle; English is in the bundle | part of the Front server's build, read at startup |
| The [User's language](../../../GLOSSARY.md#messages) comes from | the `lang` cookie, `navigator.languages` | the `lang` cookie, `Accept-Language` |
| Problem details get their text | in the `hono` extension | while they pass through the Front server |

With [Hono behind](../hono-behind/README.md#language) the [Render server](../../../GLOSSARY.md#ui) takes the Front server's place: the templates run there, and it adds the text to problem details when the system asks it to.

With [Jablona](../jablona/README.md#language) the templates run in the system's server, so it does the same itself, while it renders. Its calls are Java instead of the TypeScript below, `Msg.reservationListPersons(Msg.count(vm.persons()))` for `t("reservation.list.persons", {count: vm.persons})`; the rules and the catalogs are the same.

```mermaid
flowchart LR
    S["system's server<br/>data, Message codes + parameters"]
    subgraph E["where the templates run"]
        T["templates<br/>t(code, params)"]
        C["Message catalog<br/>of the User's language"]
        C --> T
    end
    S -->|"Envelope, problem details"| T
    T -->|"HTML with finished text"| U["page"]
```

A template names its texts and formats its values through four functions:

```ts
html`
  <h1>${t("reservation.list.title")}</h1>
  <p>${t("reservation.list.persons", {count: vm.persons})}</p>
  <p>${formatDate(vm.start, {dateStyle: "medium", timeStyle: "short"})}</p>`
```

```json
{
  "reservation.list.title": "Reservierungen",
  "reservation.list.persons": ".input {$count :integer} .match $count one {{{$count} Person}} * {{{$count} Personen}}"
}
```

## Where it sits in TTA

In the inbound HTTP module of the UI, in its templates and their build. No Receiver, Service or domain type knows a language, with Jablona neither: only its rendering does, and no View model or Envelope depends on one. So a View model stays cached once per record, not once per record and language.

What stays English, in every module: problem details' `detail` and `title`, and every log line. They are for developers and for API clients. A client of a JSON API may translate the codes itself, with catalogs of its own.

## Rules

### Where text is made

- **Text is translated where the templates run**, the templates' own text and the Message codes in the View model alike. Nothing else of the system translates.
- **View models carry data**: ids, numbers, a status in lower case, ISO instants. Never composed text such as "Booking 7 is confirmed": the template composes it, with a code.
- **Problem details get their text on the way to the form.** Each violation carries a code and parameters. The `hono` extension (htmx + Hono) or the Front server (Hono in front) adds the translated text to each violation as the member **`text`**, next to the code and its parameters. For a [Business rule](../../../GLOSSARY.md#validation) the [Problem type](../../../GLOSSARY.md#http-errors) is the code, the full URI, and the problem's own members are its parameters; the problem itself gets the `text`. A code the catalog does not have gets the server's `detail` (or `title`) as its `text`; `about:blank` gets none. The Form problems extension only shows text: `text`, or `detail` if there is none. It works the same in both UIs and needs no catalog.
- **The browser's own form checks show the server's message.** The View model carries a code and parameters for each validity state of a field (`valueMissing`, `rangeUnderflow`, …). The template writes their text into the field as one attribute per state, `data-validity-value-missing="…"`, and on `invalid` the extension hands it to `setCustomValidity`. A code without a message writes no attribute, and the browser shows its own.

With an [OpenAPI spec](../openapi/README.md) the member `text` is not part of the spec: the system's server never sends it. Only the browser's TypeScript type has it.

### The User's language

The first of these that applies:

1. The [Language setting](../../../GLOSSARY.md#messages), if that language has a catalog.
2. The browser's languages in their order (`navigator.languages`, or the `Accept-Language` header): the first whose tag, or whose base language, has a catalog.
3. English.

The Language setting is a cookie:

| | |
|---|---|
| Name and value | `lang`, the BCP 47 tag as chosen |
| Attributes | `Path=/`, `SameSite=Lax`, `Max-Age` of one year; not `HttpOnly`, since the page writes it |
| Language no longer offered | ignored, not deleted |
| System's server | receives it too, and ignores it |

- **Switching.** A `<select>` at the right end of the navbar, next to the [Menu](../../../GLOSSARY.md#ui), labelled with the code `app.language`. It has one entry per catalog, each named in its own language by `Intl.DisplayNames` (a lower-case `français` is right). It writes the cookie and reloads the page. **Unsaved input is lost**; that is accepted.
- **URLs have no language.** Page URLs, the Page table and the static shell are the same for all languages.
- **The region is borrowed for formats only.** If a browser language has the same base as the User's language, numbers and dates are formatted with its full tag: with the setting `de` and a `de-CH` browser, the text is German and the numbers are Swiss. Otherwise the language itself is used.
- **`<html lang>` is the catalog's tag**, since it describes the text: a `de-CH` browser gets `de`.
- **Answers that depend on the language say so.** Where a server renders the page, it answers `Vary: Cookie, Accept-Language` and `Cache-Control: private`.

### The Message catalog

- **Format**: one flat JSON file per language tag, from code to message. A message is [MessageFormat 2](https://unicode.org/reports/tr35/tr35-messageFormat.html), Unicode's message standard: `{$name}` for a parameter, `.match` for plurals and choices.
- **Catalogs are complete.** The build fills every gap with English, so a page needs one catalog only.
- **A region's catalog is its base plus overrides**: `pt-BR` is `pt` with the `pt-BR` messages over it.
- **Parameters are typed JSON values**: numbers as numbers, dates as ISO strings. The message formats them (`{$max :number}`, `{$d :datetime}`), the server never does. A value that is text on the server stays text.
- **Plain text only.** No HTML and no MessageFormat markup in a message. The result goes through the template's normal escaping.
- **Something missing never breaks the page:**

| Missing | The user sees |
|---|---|
| a code the catalog does not have | the server's English text if there is one, else the code |
| a parameter | `{$name}` in the text, and a warning in the console |
| the whole catalog (htmx + Hono: the fetch failed) | English, and one warning in the console |

### Text in templates

| Function | For |
|---|---|
| `t(code, params?)` | the project's own texts; code and parameters are type-checked |
| `translate(code, params, english?)` | codes that arrive as data, such as a violation's; not type-checked, with the English fallback |
| `formatNumber(n, opts?)` | a number on its own |
| `formatDate(iso, opts?)` | a date or time on its own |

- **Templates import these four and know nothing about the runtime.** Each UI has its own implementation, so the templates stay the same in both.
- **Codes** are `<slice>.<component>.<element>`, lower case with dots: `reservation.form.submit`. Shared texts start with `common.`, the frame's with `app.` (`app.name`, `app.language`).
- **English text is in `en.json` and nowhere else**: no text in a template, not even as a default (`t("x", "Save")`), since it would drift from the catalog.
- **The codes are typed.** A type generated from `en.json` lists each code with its parameters. An unknown code, a missing or an extra parameter fails the build.
- **A Page's title is a code** (`reservation.list.title`), declared where the [Page table](../../../GLOSSARY.md#ui) is. The Menu entry and `document.title` are its translation.
- **The static shell holds no text.** Its `<title>` is set after the first render.
- **A status picks a code per value, each written out as a literal**, not put together from parts. Otherwise neither the compiler nor the check for unused codes sees it.
- **A sentence with an element inside it is split** into `…before`, `…link` and `…after`, with a note to translators that the three belong together. The order of the parts is fixed for all languages.

### Generating the catalogs

A message comes from one of three places. The first that has it wins:

1. the project's JSON file for the language,
2. the project's message bundle of the validation library,
3. the validation library's own message bundle.

```mermaid
flowchart LR
    HV["validation library's bundles"] --> S1
    PP["the project's bundles<br/>(custom constraints)"] --> S1
    S1["stage 1: a library<br/>bundle syntax → MessageFormat 2"] --> M["one JSON file per<br/>bundle language"]
    M --> S2
    PJ["the project's messages<br/>one JSON file per language"] --> S2
    S2["stage 2: the project's UI build<br/>merge, fill gaps, check"] --> K["complete catalogs"]
    PJ -->|"en.json"| TY["typed codes"]
```

- **The project's JSON files hold** the templates' texts, the Business rules' Problem types as codes, and overrides of validation messages.
- **A custom constraint's message is written once**, in the validation library's message bundle.
- **Offered languages** are those with a JSON file in the project, and always English. If the validation library lacks such a language, its messages are shown in English.
- **Stage 1 reads the bundles from the project's own class path**, so their version is the one the server runs.
- **Without Validation there is no stage 1.** Stage 2 then works from the project's JSON files alone.

Stage 2 checks the messages:

| Fails the build | Warns |
|---|---|
| a message that is not valid MessageFormat 2 | the project's own codes a language lacks, one line per language |
| a parameter the English message does not have (leaving one out is fine) | a code in `en.json` that no source names as a quoted string |
| a code in a translation that neither `en.json` nor the bundles have | |

Gaps in the validation library's own translations are filled without a warning, and overrides of its messages are not reported as unused.

**A gap never fails the build.** If it did, people would copy the English text into the translation, and the gap would be hidden.

### Time zone

A time zone setting is a topic of its own and not part of this Technique. Without one, `Intl` formats in the zone of the place where the templates run: the user's zone in the browser, but the **process's zone on the Front server**, so the two UIs may show different times for one instant. The Scaffolder accepts that and says so at `formatDate` ([svene/2026-11-29_tta-scaffolder#82](https://github.com/svene/2026-11-29_tta-scaffolder/issues/82)).

## Applying it to a new feature

**Adding a text**

1. Add the code and its English message to `en.json`.
2. Use it with `t(…)`. Send the values it needs as data in the View model.
3. Add it to the other languages, or leave the build's warning until the translator has.

**Adding a page**: its title is a code as well. **Adding a Business rule**: add its Problem type as a code, the full URI, with the members of its problem details as parameters: `"https://example.org/problems/table-not-occupied": "Table {$table :integer} is not occupied."`. **Adding a custom constraint**: put its message into the validation library's bundle, per language.

**Adding a language**

1. Add the project's JSON file named after its tag. The build and the switcher pick it up.
2. Read the build's output: it fails on broken messages and lists what is not translated yet.
3. Nothing else: no code, and [no new spec](#testing).

**Removing a language**: delete its JSON file. If it is the one the language spec uses, delete or change the spec.

## Testing

- **The language function** is pure, so unit tests cover the fallbacks: cookie, browser languages, base language, format tag, a cookie whose language is no longer offered. `t` and `translate` are tested next to it, with a missing code and a missing parameter.
- **The Front server** (Hono in front): `Accept-Language` and the cookie choose the language, the `Vary` header, `<html lang>`, the [finished texts the browser needs](../../technologies/hono-quarkus/README.md#the-browsers-own-texts), and the member `text` in problem details.
- **End-to-end tests stay English**, with [an explicit `locale`](../e2e-testing/README.md#specs).
- **One end-to-end spec covers one translated language**, `language.spec.ts`:
  1. a browser in that language gets the heading, the Menu, the title and `<html lang>` in it;
  2. the switcher writes the cookie, the page reloads, and the choice wins over the browser's languages;
  3. a boosted navigation stays in the language, and the title follows;
  4. a plural ("1 Person") and a time are right;
  5. with Validation, a blank name shows the server's message in the language, natively on the field;
  6. htmx + Hono only: if the catalog answers `404`, the page is English and does not reload.
- **Another language needs no new spec.** It adds only texts, and the build checks those.
- **The generation's checks** are tested where they are made, in the Scaffolder and in the library, not in each project.

## Trade-offs

**What it costs.** Measured in the prototype, with htmx + Hono:

| | Before | After |
|---|---|---|
| Bundle, minified | 15,427 B | 48,093 B |
| Bundle, gzip | 5,346 B | 15,313 B |

So about 10 kB gzip more. Of the minified bundle, the MessageFormat library is 22,897 B and the English catalog 6,574 B. The German catalog is a file of 6,909 B. The time to the first heading showed no measurable difference:

| | English | German |
|---|---|---|
| htmx + Hono | 60–97 ms | 64–93 ms |
| Hono in front | 67–95 ms | 62–91 ms |

**What was rejected:**

| Instead of | Rejected | Because |
|---|---|---|
| translating where the templates run | HTML with codes, replaced in the browser | a flash of untranslated text; breaks without JavaScript; undoes server rendering |
| the Front server adding `text` | the browser translating problem details with Hono in front too | two places translate, both need the catalog, and the bundle grows |
| one mode of the Form problems extension | text in one UI, codes in the other | two modes to build and test |
| a cookie | a URL prefix (`/de/…`) | every Page URL, the Menu, the redirect to the Default page and the shell's Page table lookup would need it |
| | `localStorage` alone | the first page load does not bring it to the Front server |
| | a profile on the server | out of scope: the setting lives in the browser |
| writing the cookie in the page | an endpoint for it | the system would serve a UI concern, and the two UIs would work differently |
| reloading on a switch | re-rendering in place | a new catalog and every component fetched again: more code for a rare action |
| MessageFormat 2 | ICU MessageFormat 1 | the apostrophe trap, a larger library (about 10 kB), the older standard; that its `{name}` matches the bundles' saves little, since some messages need rewriting anyway |
| | a plain lookup with `Intl` | a format of our own, without choices or formatting inside a message |
| | i18next | 17 kB, `{{ }}`, a key per plural form, and dotted codes need `keySeparator: false` |
| | Java's `MessageFormat` | numbered parameters only, no CLDR plural rules |
| complete catalogs, English as JSON | `.properties` files for the project's messages | they would need converting, and have their own escaping |
| a shared library for stage 1 | a generator in each project | every project would copy the table of rewritten messages |
| | catalogs released as files | they drift from the validation library's version |
| importing `t` | passing `t` into every template, or the language on the View model | changes the route table and every signature; the system's server needs no locale |
| codes with typed parameters | English text as the key, free-form names, or a type of the codes without parameters | the code would change with the text; no convention to find a text by; a forgotten `{$count}` goes unnoticed |
| formatting functions | a message per bare number or date | a catalog entry just to show a bare value |
| one spec for one language | the whole suite per language, or a convention test per language | slow, and it tests the same code again |

**What may change later:**

- The built-in `Intl.MessageFormat` (Stage 1 today) may replace the library; the catalogs stay.
- Messages are parsed in the running app, on first use. If the bundle's size matters, the build can compile them instead.

**Limits.** Not covered: right-to-left languages, a translation workflow (tools, hand-over to translators), emails and PDFs.

## Sources

- The decisions, from the map [An i18n Technique](https://github.com/svene/2026-12-06_tta/issues/62): [where text is translated](https://github.com/svene/2026-12-06_tta/issues/69), [the Language setting](https://github.com/svene/2026-12-06_tta/issues/72), [the catalog's format](https://github.com/svene/2026-12-06_tta/issues/73), [how a page gets its catalog](https://github.com/svene/2026-12-06_tta/issues/74), [generating the catalogs](https://github.com/svene/2026-12-06_tta/issues/75), [text in templates](https://github.com/svene/2026-12-06_tta/issues/76), [testing per language](https://github.com/svene/2026-12-06_tta/issues/62#issuecomment-7862096352). Message codes themselves: [#56](https://github.com/svene/2026-12-06_tta/issues/56).
- The research: [libraries and formats](https://github.com/svene/2026-12-06_tta/issues/70), [Bean Validation's messages](https://github.com/svene/2026-12-06_tta/issues/71).
- The prototype: [its result](https://github.com/svene/2026-12-06_tta/issues/62#issuecomment-7851040045) and [FINDINGS.md](https://github.com/svene/2026-12-06_tta/blob/prototype/i18n/prototypes/i18n/FINDINGS.md) with the measurements.
