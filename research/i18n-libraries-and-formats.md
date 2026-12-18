# i18n libraries and message formats for the browser

Research for [#70](https://github.com/svene/2026-12-06_tta/issues/70), part of the map [#62](https://github.com/svene/2026-12-06_tta/issues/62). Researched 2026-12-18. Findings only; no decision is taken here.

**Question.** Which i18n libraries and message formats fit a page whose templates are Hono `html` templates in the browser (htmx + Hono) or on a Front server? For each: plurals, number and date formatting, parameter syntax, bundle size, build step or runtime parser, a missing code, and distance to Hibernate Validator's message templates.

**Vocabulary.** A Message code is looked up in a Message catalog (one per language, served by the application). A code missing from the catalog falls back to the English text the server sent with it (decided in [#56](https://github.com/svene/2026-12-06_tta/issues/56)). That fallback is outside every library below, so the table's "missing code" column says what the library does when the application does nothing.

## Summary

| | Plain `Intl` + lookup | ICU MessageFormat 1 (`intl-messageformat`, FormatJS) | MessageFormat 2 (Unicode) / `Intl.MessageFormat` | i18next | Java `MessageFormat` |
|---|---|---|---|---|---|
| Parameter syntax | your own (e.g. `{min}`) | `{min}` | `{$min}` | `{{min}}` | `{0}` (index only) |
| Plurals | `Intl.PluralRules`, you write the selection | `{n, plural, one {..} other {..}}` | `.match $n` with `one`, `*` | one key per form: `item_one`, `item_other` | `ChoiceFormat` ranges, no CLDR rules |
| Number/date in message | call `Intl.NumberFormat` / `DateTimeFormat` yourself | `{n, number}`, `{d, date, short}` | `{$n :number}`, `{$d :datetime}` | `{{v, number}}`, `{{d, datetime}}` | `{0,number}`, `{1,date,short}` |
| Runtime parser | none | yes (precompile to AST removes it) | yes (polyfill) | none for the string, a small interpolator | n/a (server) |
| Measured size, minified / gzip | 0 | 34.3 KB / 10.1 KB | 24.0 KB / 8.0 KB (`messageformat` 4.1.0) | 52.4 KB / 17.0 KB | n/a |
| Missing argument | n/a | throws | warns, renders `⁨{$name}⁩` | leaves `{{name}}` in the text | renders `{1}` |
| Missing key | your lookup | your lookup (library only formats) | your lookup | returns the key | `MissingResourceException` (bundle, not this class) |
| Distance to Hibernate Validator's `{min}` | identical | identical for `{min}`; `${..}` breaks | differs (`$`) | differs (`{{ }}`) | differs (index) |

## Hibernate Validator's templates (the source of most messages)

Source: [Hibernate Validator 9 reference, section 4.1](https://docs.hibernate.org/validator/9.0/reference/en-US/html_single/) and [the bundled `ValidationMessages.properties`](https://github.com/hibernate/hibernate-validator/blob/main/engine/src/main/resources/org/hibernate/validator/ValidationMessages.properties) (98 entries on `main` when read).

- Message parameters are `{name}`, where the name is a constraint attribute: `size must be between {min} and {max}`. Resolution order: message parameters first, then constraint attribute values, then Jakarta Expression Language (EL) message expressions `${...}`. Parameter interpolation takes precedence over EL, so `${value}` yields a literal `$` before the value (reference example: `Price must not be higher than ${value}` gives `$100000`).
- The validated value and custom variables are only reachable through EL (`${validatedValue}`), not `{validatedValue}`.
- EL objects: constraint attributes, `validatedValue`, and `formatter.format(String, Object...)` (behaves like `java.util.Formatter`). The default feature level is `BEAN_PROPERTIES`.
- Escapes: `\{`, `\}`, `\$`, `\\`.
- In the shipped English bundle, EL appears in `DecimalMax` and `DecimalMin` (`must be less than ${inclusive == true ? 'or equal to ' : ''}{value}`), in `LuhnCheck`, `Mod10Check`, `Mod11Check` (`${validatedValue}`) and in `time.DurationMax`/`DurationMin` (long chains of ternaries for singular/plural of days, hours, ...). `@Size` itself uses only `{min}` and `{max}` in the bundle; EL for `@Size` appears only in a project's own message such as the reference's `'${validatedValue}'` example. The ticket text and map name `@Size` and `@DecimalMin` as the EL cases; by the bundle, `@Size` is not one.
- The reference states the interpolation as an ordered algorithm defined in the Jakarta Validation spec (section 6.3.1.1).

Consequence for every format below: `{min}` and `{value}` carry over unchanged only where the parameter syntax is `{name}`; `${...}` has no equivalent in any of them and has to be rewritten or computed away (below).

## Plain `Intl` with a hand-written lookup

Sources: [ECMA-402](https://tc39.es/ecma402/) (`Intl.PluralRules`, `NumberFormat`, `DateTimeFormat`), [MDN `Intl.PluralRules`](https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Intl/PluralRules).

- `Intl.PluralRules(locale, {type}).select(n)` returns one of `zero`, `one`, `two`, `few`, `many`, `other` for cardinal (default) or ordinal numbers. MDN lists it as Baseline "Widely available" since September 2019. In ECMA-402 the plural rule selection (`PluralRuleSelect`) is implementation-defined; browsers take the data from CLDR in practice (not stated in the text read).
- Checked on Node 26: `new Intl.PluralRules('pl').select(5)` gives `many`; `supportedLocalesOf(['xx','de-CH'])` returns only `de-CH`, so an unsupported locale silently falls to the runtime default.
- Number and date formatting come for free in the user's language: `new Intl.NumberFormat('de-CH', {style:'currency', currency:'CHF'}).format(1234.5)` gives `CHF 1'234.50`; `DateTimeFormat('fr', {dateStyle:'long'})` gives `18 décembre 2026`.
- A lookup is a few lines: `catalog[code]` returns a template; `{name}` is replaced from the parameters; a plural is a nested object `{one, other}` chosen by `PluralRules.select`. Size: no library. Parser: none. Build step: none.
- What it lacks: formatting inside the text (a number or a date in a message needs the code to format it first and pass the string), select/gender, escaping rules, and a translators' tooling ecosystem. The catalog format is then the project's own.
- Missing code: whatever the lookup does, so the English fallback (decided in #56) is a one-line `?? serverText`.

## ICU MessageFormat 1 in the browser: `intl-messageformat` (FormatJS)

Sources: [FormatJS `intl-messageformat`](https://formatjs.github.io/docs/intl-messageformat), [FormatJS advanced usage](https://formatjs.github.io/docs/guides/advanced-usage). Behaviours below were run with `intl-messageformat` 12.2.1.

- Syntax: ICU. `{name}`, `{n, number}`, `{d, date, short}`, `{n, plural, =0 {..} one {# message} other {# messages}}`, `select`, `selectordinal`. `#` is the formatted number. Numbers and dates use `Intl.NumberFormat` and `Intl.DateTimeFormat`; number skeletons (`::currency/EUR`) and a subset of date skeletons are supported.
- Escaping: an apostrophe starts quoted text, so `'{foo}'` outputs `{foo}`. Checked: Hibernate Validator's `DateTimeFormat.message` (`... format '{pattern}'`) formats as `... format {pattern}`: the apostrophes swallow the parameter. So bundled messages with a `'` next to a `{` change meaning.
- Plurals: CLDR categories via `Intl.PluralRules`; plural logic lives inside the message, so a translator can write the language's own forms. Compare Hibernate Validator, where plurals are EL ternaries (`${days == 1 ? ' 1 day' : ...}`) that are English-only by construction.
- Runtime parser: yes for string messages (parsed in the constructor). Optional precompile with `@formatjs/cli compile` to an AST; with all messages precompiled the parser can be aliased to its `no-parser.js` build, which makes the build step mandatory. The AST is slightly larger than the string but compresses well.
- Size measured with esbuild (minify, ESM, only `IntlMessageFormat` imported): 34,293 bytes, 10,146 bytes gzip, parser included. Runtime dependencies are `@formatjs/icu-messageformat-parser` and `@formatjs/fast-memoize`. The FormatJS page names no figure.
- Missing argument: throws (`The intl string context variable "name" was not provided`); the docs say a value must be supplied for every argument. A `{pattern}` with `${..}` text is a `MALFORMED_ARGUMENT` error (checked), so EL cannot be left in a message.
- A missing code is not the library's concern (it formats one message you give it).
- Distance to Hibernate Validator: `{min}`, `{max}`, `{value}`, `{regexp}` work as they are (checked on `Size`, `Pattern`, `Digits`, `Range`). Needs rewriting: EL, the apostrophe case, and `\{` escapes (ICU uses `'`). `$` before `{value}` stays literal (`$100000`).

## MessageFormat 2 and `Intl.MessageFormat`

Sources: [TC39 proposal-intl-messageformat](https://github.com/tc39/proposal-intl-messageformat), [Unicode MessageFormat WG, syntax](https://github.com/unicode-org/message-format-wg/blob/main/spec/syntax.md), [WG repository](https://github.com/unicode-org/message-format-wg), [messageformat.unicode.org](https://messageformat.unicode.org/docs/).

- Status of the standard: the WG repository calls MessageFormat 2.0 "a stable part of CLDR" (normative text in TR35); some default functions and `u:` namespace items are still Draft. The page names no CLDR version.
- Status of the browser API: `Intl.MessageFormat` is a TC39 Stage 1 proposal (champions Eemeli Aro and Ujjwal Sharma). `Intl.MessageFormat` is `undefined` on Node 26 (checked). It cannot be relied on in a browser; a polyfill exists (`mf2-messageformat` per the proposal; the `messageformat` npm package 4.1.0 implements MF2, checked). The proposal says the shape of `MessageData` is still under discussion.
- Syntax: `{$var}` placeholders; functions `{$now :datetime}`, `{$n :number}` with options (`{$now :date length=long}`); plural/select through `.match`, one selector per variant key, `*` catch-all required in at least one variant:
  ```
  .input {$count :number}
  .match $count
  one {{You have {$count} notification.}}
  * {{You have {$count} notifications.}}
  ```
  Markup as `{#b}...{/b}`.
- Checked with `messageformat` 4.1.0: plural example above gives `1 message` and `5 messages`. Size with esbuild: 23,950 bytes, 8,009 gzip.
- Missing argument: the proposal's fallback is the source text in braces (`{$place}`) with a warning through `onError`; the library printed `⁨{$name}⁩` with bidi isolation marks and a warning (checked), no throw.
- Distance to Hibernate Validator: `{min}` becomes `{$min}`; a mechanical rewrite for `{name}`, but needing a generation step. `${..}` still has no equivalent.
- The two ICU generations are not interchangeable: the proposal's data model follows MF2, not ICU MessageFormat 1.

## i18next

Sources: [plurals](https://www.i18next.com/translation-function/plurals), [formatting](https://www.i18next.com/translation-function/formatting), [interpolation](https://www.i18next.com/translation-function/interpolation), [configuration options](https://www.i18next.com/overview/configuration-options). Behaviours run with 27.2.15.

- Syntax: `{{name}}` (prefix and suffix configurable). Values are HTML-escaped by default (`escapeValue`); `{{- name}}` skips it per placeholder. Nesting `$t(key)`.
- Plurals: one catalog entry per CLDR form, keyed `item_one`, `item_other`, chosen with `t('item', {count})` through `Intl.PluralRules`; `_zero` is honoured when present; ordinals use `_ordinal_one`. Since 27.1.0 a missing form falls back to the language's `_other`. A translator edits several keys per message instead of one string.
- Formatting inside strings: `{{val, number}}`, `datetime`, `currency`, `relativetime`, `list`, with options in the placeholder or the call; they use `Intl`. Custom formats can be registered.
- Runtime: no parser for a message string; the library is a framework: namespaces, backends, language detector, plugins. Size: 52,435 bytes, 17,025 gzip for the bare core (checked); backend and detector plugins are separate packages.
- Missing: `t('missing.key')` returns the key (checked); with `defaultValue` returns it (checked), which is the English-text-from-the-server fallback built in. A placeholder without a value stays as `{{name}}` in the output (checked). Options: `fallbackLng`, `parseMissingKeyHandler`, `missingInterpolationHandler`, `saveMissing` (the docs advise it off in production), `returnEmptyString` (default `false`: an empty string counts as missing).
- A language with no loaded resources also returns the key: `t('n', {lng:'de'})` returned `n` before a `de` resource was added (checked). Load the language's catalog before switching.
- Separators matter for codes: `keySeparator` `.` and `nsSeparator` `:` (defaults) split a key such as `jakarta.validation.constraints.Size.message` into a nested path unless set to `false`; the flat dotted codes of Hibernate Validator need `keySeparator: false`. (Defaults from the configuration page; the consequence is derived, not run.)
- Distance to Hibernate Validator: `{{min}}` against `{min}`; mechanical rewrite, `${..}` still unsupported. Plurals become key suffixes, which diverge from the one-message-per-code model.

## Java `MessageFormat` (as in `.properties` files)

Source: [`java.text.MessageFormat`, Java SE 21](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/text/MessageFormat.html).

- Syntax: `{0}`, `{0,number}`, `{0,number,#.##}`, `{1,date,short}`, `{1,time}`, `{0,choice,0#no files|1#one file|1<many files}`. The argument is an index into an array, not a name. A pattern with `{min}` is not valid: the grammar allows only a non-negative integer.
- Plurals: only `ChoiceFormat` (numeric ranges); no CLDR rules, so no `few`/`many`.
- Quoting: `'` is the quote and `''` a literal quote, same trap as ICU (documentation warns localizers often get it wrong).
- Missing argument: rendered as `{1}` (`new MessageFormat("Hello {0} and {1}").format(new Object[]{"Ann"})` gives `Hello Ann and {1}`). Type mismatch throws `IllegalArgumentException`.
- Not the format Hibernate Validator uses: its `{param}` and `${...}` are its own interpolator over `.properties` entries, not `MessageFormat`. So `MessageFormat` appears only if the project wrote `.properties` for its own non-validation messages with `{0}`.
- There is no JavaScript implementation; in the browser only a reimplementation would carry this syntax, and it was not found among the primary sources. Comparison is therefore for the format, not for a library.

## Observations across all the options

- Only plain lookup and `intl-messageformat`/MF2 can keep the server's `{name}` parameters without a rewrite; of these only ICU MessageFormat 1 uses the same `{name}` token. MF2 adds `$`, i18next doubles the braces, Java uses indexes.
- No option understands `${...}`. The EL cases in the shipped bundle are `DecimalMin`, `DecimalMax`, `LuhnCheck`, `Mod10Check`, `Mod11Check`, `DurationMax`, `DurationMin`. Every option therefore needs the generation step that turns Hibernate Validator's bundle into a Message catalog to handle EL, whichever format the catalog has. The three patterns that appear are a conditional fragment (`inclusive == true ? ...` becomes a `select` in ICU/MF2, or a second code), `${validatedValue}` (becomes a parameter the server sends), and singular/plural ternaries (become `plural` in ICU/MF2).
- Plural and select inside the message (ICU, MF2) or as separate codes (i18next, plain lookup with nested forms) is the main difference in how a translator works.
- Number and date formatting is `Intl` in every browser option; the libraries differ only in whether the format is written into the message.
- Not in the primary sources and not decided here: whether the Message catalog's file format should be the library's native format or a neutral one that all of them can be generated from.

## Sources

- [TC39 proposal-intl-messageformat](https://github.com/tc39/proposal-intl-messageformat)
- [Unicode MessageFormat WG: repository](https://github.com/unicode-org/message-format-wg), [syntax.md](https://github.com/unicode-org/message-format-wg/blob/main/spec/syntax.md), [site](https://messageformat.unicode.org/docs/)
- [ECMA-402](https://tc39.es/ecma402/) and [MDN `Intl.PluralRules`](https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Intl/PluralRules)
- [FormatJS intl-messageformat](https://formatjs.github.io/docs/intl-messageformat) and [advanced usage](https://formatjs.github.io/docs/guides/advanced-usage)
- i18next: [plurals](https://www.i18next.com/translation-function/plurals), [formatting](https://www.i18next.com/translation-function/formatting), [interpolation](https://www.i18next.com/translation-function/interpolation), [configuration](https://www.i18next.com/overview/configuration-options)
- [Java SE 21 `MessageFormat`](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/text/MessageFormat.html)
- [Hibernate Validator 9 reference](https://docs.hibernate.org/validator/9.0/reference/en-US/html_single/) and [`ValidationMessages.properties`](https://github.com/hibernate/hibernate-validator/blob/main/engine/src/main/resources/org/hibernate/validator/ValidationMessages.properties)
- Own runs (Node 26.2.0, esbuild 0.28.2 `--bundle --minify --format=esm`, packages `intl-messageformat` 12.2.1, `i18next` 27.2.15, `messageformat` 4.1.0 from npm on 2026-12-18); sizes are of a bundle importing only the named class and move with versions.
