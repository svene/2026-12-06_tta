# Findings: Jablona in a TTA project

A prototype for [issue #93](https://github.com/svene/2026-12-06_tta/issues/93), 2026-12-23. It starts from the Scaffolder's golden project `hono-behind+validation` (first commit, unchanged) and replaces the Render server, Hono on Node, with jhtml templates that run inside Quarkus. Used: jhtml 0.1.0-SNAPSHOT (`687c560`), Quarkus 3.40.2.1, Java 25, ICU4J 78.3.

jhtml is the earlier name of [Jablona](https://github.com/svene/jablona). On the same day the prototype moved to the released Jablona 0.1.0 and tta-libs 0.5.0. That is the version published here, and [the next section](#after-the-move-to-the-released-versions) has its results. **Everything after that section is as written before the move**, on the snapshot and with the prototype's own translation code; notes in brackets say what has changed since.

## After the move to the released versions

`changes.patch` holds this version. `./mvnw verify` passes with 200 tests, with both libraries downloaded from Maven Central into a repository that had none of ours.

| Compared with the original again | Result |
|---|---|
| HTTP answers | all 6,321 the same |
| Chromium, English and German | all 27 steps the same in each; same requests, same console messages |
| Messages | not compared here: the recorded texts are now a test of tta-libs, 14,272 of them |

What the move changed:

- **Names**: `jhtml` became `jablona` in the packages, the artifacts, the file extension and `JablonaConventionsTest`. The markup of the templates did not change.
- **The translation code is gone from the project**: `Translator`, `Texts`, `MessageFunctions`, `UserLanguage`, `ProblemTexts` and `MessagesGenerator`, now `tta-i18n-runtime` and `JavaMessagesWriter` of `tta-i18n`. Production code went from 2,408 to 1,827 lines.
- **14 tests fewer** (214 before): `TranslatorTest`, `TextsTest` and the recorded texts moved to tta-libs too.
- **Message parameters are typed**: `Msg.orderKitchenLine(Msg.item(line.item()), Msg.quantity(line.quantity()))`. Two swapped parameters of the same type, `number` and `seats`, now fail the build; before, nobody noticed.
- **`ProblemTexts.withTexts` takes a `Map`**, so `HtmlRenderFilter` converts the problem details with Jackson first.
- **The language is chosen by** `Msg.LANGUAGES.choose(langCookie, acceptLanguage)`; the list of languages is `Msg.LANGUAGES.tags()`.
- **Compile errors name the template**: a Maven build repeats each one with the `.jablona` file and its line.
- **The size is the same**: 36.9 MB, 15.2 MB of it ICU4J.

I planted the mistakes in the view model, the Message codes, their parameters, the catalogs and the route table again, and each failed the build. Not repeated: the mistakes that only `JablonaConventionsTest` catches, the build and answer times, the memory, and live reload.

## Recommendation

**Make jhtml a Technique**, after these two steps [both done; [the Technique](https://github.com/svene/2026-12-06_tta/blob/main/docs/techniques/jablona/README.md)]:

1. jhtml is renamed and released, since nobody else can build this project before that.
2. The translation code of this prototype moves into tta-i18n. It is the largest part of the work, about 590 lines, and no project should carry its own copy.

The browser cannot tell the two applications apart. Production loses a second process, a second image and the 503 case between them. A template, its view model and its texts are now checked by one compiler. The price is a 15 MB library for MessageFormat 2 and editor support that is still a prototype.

I would offer it next to Hono behind at first, and make it the default once the IntelliJ plugin is finished.

## Results

| Compared with the original | Result |
|---|---|
| Messages, English and German | all 13,936 texts the same: 95 messages, 8 locales for formats, also with missing and invalid parameters |
| `:duration` | all 216 cases in `short`, `long` and `narrow` the same |
| HTTP answers | all 6,321 the same: status, body and five headers |
| Chromium, English and German | all 27 steps the same in each; same requests, same console messages |
| Java tests | 214 pass (212 before); the JSON wire tests of the UI are unchanged |

- **HTTP answers** covers every page and component route as page load, htmx fragment, htmx full page and JSON, with seven language settings (`Accept-Language` and the `lang` cookie), and valid and invalid forms, in six states of the restaurant. Asset version and times were masked, since they differ between two runs.
- **The browser steps** cover native validation texts, problem details on the fields, push to a second tab and to the kitchen, typed text that survives a push, the Menu and Back with the push channel kept, the language switch, and the error banner. The DOM, the input values and the validation messages were compared.
- **Nothing had to be given up**: same URLs for HTML and JSON, form errors as problem details (ADR 0005), push, and the Restaurant page with parts of the order slice.

### Size, build and runtime

| | Original | Prototype |
|---|---|---|
| Production code, Java, TypeScript and jhtml with build scripts | 2,408 lines | 2,408 lines |
| of which templates and their text helpers in the slices | 305 (TypeScript) | 327 (jhtml 289, Java 38) |
| POMs | 546 lines | 373 lines |
| Tests, Java / TypeScript | 2,518 / 262 lines | 2,493 / 51 lines |
| First `verify` of a checkout, one run | 32.8 s | 27.7 s |
| `clean verify`, median of 3 | 30.4 s | 27.0 s |
| `clean package -DskipTests`, median of 3 | 7.8 s | 8.1 s |
| Quarkus application | 21.6 MB | 36.8 MB, 15.2 MB of it ICU4J |
| Also needed in production | Node (150 MB) and a 0.2 MB bundle | nothing |
| Memory (RSS) after the same load | 230 MB + 123 MB Node | 224 MB |
| `/restaurant`, median answer | 0.55 ms | 0.33 ms |
| `/uiroute/OrderForm`, median answer | 0.44 ms | 0.15 ms |

Lines are without blank lines, comments, vendored files and message catalogs. The equal totals are a coincidence: the Render server's code went, the translation code came. With that in tta-i18n, about 1,820 lines would remain. The times are from one computer, with Maven and npm caches filled, and the answer times from one client on the same machine: good for comparing the two, not as absolute numbers.

## What worked

- **The templates moved almost line by line.** All 11 component templates and the shell keep their markup and whitespace. `each`, `attr`, nested templates and `switch` expressions were enough, and nothing needed `raw`.
- **The compiler now checks more.** I planted mistakes, and each failed the build: a renamed view model field, an unknown Message code, a missing or swapped message parameter, a template paired with the wrong view model, a value where jhtml allows none. `JhtmlConventionsTest` caught the rest: a wrong Action name or verb, a literal route URL, `raw`, a missing `hx-sync`, a form without `hx-swap="none"`.
- **Line numbers in errors are right**: line N of the message is line N of the `.jhtml` file.
- **ArchUnit sees the templates**, because they are classes. The original's `app/routes.ts` was a cross slice that used both feature slices; no test noticed. Now each `*UiReceiver` pairs its own routes with its templates (`UiComponent`), and the dependency is gone.
- **Two slices on one page** needed nothing new: the Restaurant page loads the order slice's component by its route name.
- **The Receivers stay as they were.** They answer JSON envelopes and the wire tests check those. `HtmlRenderFilter` makes the HTML, so whether a caller gets HTML or JSON is no concern of a slice.
- **Live reload** showed a changed template after 2 to 3 seconds, also after a compile error was repaired.

## What was awkward

- **ICU4J's MessageFormat 2 does not fit out of the box.** Used directly it gave 9,080 of the 13,936 texts right. It has no `:duration`, throws on missing values, and treats ISO times and fractions differently. The prototype brings its own functions (`MessageFunctions`), and has to rename them to `own:…` inside each message, because ICU4J prefers its own functions of the same name.
- **The classes for it are a technology preview** in ICU4J, so an update may change them. `TranslatorTest` would show it: it compares with the recorded TypeScript texts.
- **tta-i18n only knows TypeScript.** It writes no Java accessors, so the prototype has a generator of its own (`MessagesGenerator` writes `Msg.java`). [Solved: `JavaMessagesWriter` in tta-libs 0.5.0.]
- **A new Message code needs a restart of dev mode**, since Maven generates `Msg.java`. The original needed a Maven run for it too. A changed message shows at once, but only with `quarkus.live-reload.watched-resources`, which lists each language.
- **Action URLs name the method as a string**, `actionUrl(OrderActionReceiver.class, "place", vm.table())`. Only a test checks it, not the compiler.
- **Message parameters are positional** in Java: `Msg.orderKitchenLine(item, quantity)`. Two of the same type can be swapped unnoticed. TypeScript named them. [Solved: typed parameters.]
- **Compile errors name the generated file** under `target/`, not the `.jhtml` file. [Solved for Maven builds; dev mode still names only the generated file.]
- **Isolation is gone.** A template that loops forever or eats memory now does so inside Quarkus. Failures by exception are handled: a `500` as error page or problem details.
- **Node is still in the build** for the browser bundle, 243 lines of TypeScript, with its install and type check.

## What must change

**jhtml**

1. Release it under its final name. Required. [Done: Jablona 0.1.0.]
2. Finish the IntelliJ plugin. I worked without one, so this prototype says nothing about its quality.
3. Name the `.jhtml` file in compile errors. [Done for Maven builds.]
4. Offer the parsed template (tags, attributes, values) to tests. `JhtmlConventionsTest` finds attributes with regular expressions, which is the weakest part of it.

**TTA**

1. tta-i18n: the Java formatter, the language choice, the texts of problem details and the generator for `Msg.java`. Publish the recorded texts as its test, so TypeScript and Java stay the same. [Done: tta-libs 0.5.0.]
2. Decide whether 15 MB for ICU4J is acceptable. The alternative is a formatter of our own on the JDK's locale data, whose plural rules are not public API. I would accept the 15 MB. [Decided: accepted, [ADR 0013](https://github.com/svene/2026-12-06_tta/blob/main/docs/adr/0013-jablona.md).]
3. Move the browser bundle (error rules, form problems, UI events, language switcher) into a published library. Then a project needs no Node at all.
4. A Technique page, an ADR next to 0012, `choosing-a-ui.md`, and later a Scaffolder Choice. `UiComponent` would help there; Hono behind should get the same fix for its route table. [The Technique and the ADR are written; the Choice is [svene/2026-11-29_tta-scaffolder#109](https://github.com/svene/2026-11-29_tta-scaffolder/issues/109).]
5. Two flaws of the original, kept on purpose here: a duration of zero gives an empty text, and `must be a number` is English in German pages, since core has it only in English.

## Not checked

- Other browsers than Chromium, and screenshots; the DOM was compared instead.
- The `digital` style of `:duration` (72 cases) and two sets of date options. No message uses them; `digital` fails the build here.
- The warnings logged for invalid message parameters were not compared one by one.
- A native image of this project. jhtml's own example builds as one; ICU4J may need configuration.
- Behaviour under many clients at once, apart from 20,000 parallel translations in a test.
- `.tta-scaffolder.properties` and `docs/tta.md` still describe the generated project, with `hono-behind=true`. `./ttaw` does not know this variant.

None of the three other repositories was changed for this. To build this project, run `mvn install` in `2026-12-22_jhtml` first. [No longer needed.]
