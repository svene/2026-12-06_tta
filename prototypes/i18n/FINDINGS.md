# Findings: a language switcher and a Message catalog (issue #62)

Versions: Scaffolder 1.11.0, Quarkus 3.40.2.1, Java 25, Hibernate Validator 9.1.5.Final, htmx 4.0.2, Hono 5.0.1,
`messageformat` 4.1.0, Playwright 1.66.

## Verdict

**The design decided in #72–#76 and #69 works in both UIs.** No decision had to be reversed. Six points need a change
or a new decision before the write-up and the Scaffolder issue:

1. View models carry data, not English text. This changes the Scaffolder's VMs and their tests (§3).
2. Gaps in Hibernate Validator's catalogs make the warning noisy. Warn only for the project's own codes (§4).
3. The generator runs as `pretypecheck`, because a convention test pins the `typecheck` script (§4).
4. In MF2 4.1.0, `:datetime`, `:date` and `:time` are draft functions (§5).
5. Hono in front: the browser still needs a few texts, for its error banners. That is a new decision (§7).
6. Hono in front: `contextStorage` breaks when two copies of hono are installed (§7).

Both prototypes pass `./mvnw verify`, their own suite, and the throwaway spec. The results:

| | htmx + Hono (hh) | Hono in front (hif) |
|---|---|---|
| Throwaway spec `proto-i18n.spec.ts` | 11/11 | 10/10 |
| Full Playwright suite, jar mode, with the spec | 53 passed, 1 skipped | 46 passed, 1 skipped |

The skipped test is the dev-reload test, which is skipped in jar mode by design.

## 1. Language setting and switcher (#72): works as decided in both UIs

- A `de-DE` browser gets German text, `<html lang="de">`, the German title (`Restaurant - hh`) and the German menu. The
  switcher shows `Deutsch`.
- A `de-CH` browser gets German text and `<html lang="de">`. `lang` is the catalog's tag. Only the formats borrow the
  region `CH`. This is by design, and the write-up should say so.
- The switcher writes `lang=de; Path=/; SameSite=Lax` with an expiry one year away, not HttpOnly, then reloads the page.
  This works in both UIs.
- `Intl.DisplayNames` gives each language's name in that language: `English`, `Deutsch`, `français`. Note the lower-case
  `français`, which is correct French.
- A `fr` cookie with an `en-US` browser gives French text where `fr.json` has it, and English in its gaps. `<html lang>`
  is `fr`.

## 2. The catalog's delivery (#74)

### htmx + Hono

- The catalog is `/i18n/de-<hash>.json`, 6,909 B, served with `public, immutable, max-age=31536000`. `BundleCaching`'s
  pattern for hashed files needed one more entry: `/i18n/[A-Za-z-]+-[A-Z0-9]+\.json`.
- The `ctx.fetch` override in `htmx_config_request` works in htmx 4.0.2. The order of requests: the catalog starts at
  67 ms and ends at 69 ms. `/uiroute/RestaurantPage` starts at 75 ms and ends at 89 ms. So no answer is rendered before
  the catalog is there.
- The shell holds no text. The menu, brand, switcher and `document.title` are filled once the catalog is ready, followed
  by `htmx.process`. No flicker was seen.
- Time to the first heading, 5 loads each: `en-US` 97, 69, 60, 60, 61 ms and `de-DE` 93, 64, 66, 82, 65 ms. The catalog
  fetch costs nothing measurable.
- A failed catalog fetch (404) gives English, one console warning (`i18n: the de catalog did not load (Error: 404);
  English is shown`) and no reload loop.
- Boosted navigation keeps German, and the title follows the page.

### Hono in front

- The catalogs are `dist/i18n/<tag>.json`, written by `scripts/build.ts`. The tags are compiled in as `__I18N_TAGS__`.
  `main.ts` reads the catalogs at startup, and a missing file fails startup. `dev` reads the sources directly.
- Pages answer `Vary: HX-Request, HX-Request-Type, Cookie, Accept-Language` and `Cache-Control: private`. `/uiroute`
  answers vary on `Cookie, Accept-Language`.
- The Front server renders German with no script in the browser: the HTML already has `<html lang="de">`, the German
  title and the menu.
- Time to the first heading: `en-US` 81, 67, 95, 72, 91 ms and `de-DE` 91, 62, 70, 63, 83 ms. They are the same.

## 3. Text in templates (#76): view models must carry data

- `t(code, params)` and `formatNumber` / `formatDate` work. Codes follow `<slice>.<component>.<element>`, and Page titles
  are codes. The reservation templates were converted. The order templates were not, to keep the prototype small.
- **The Scaffolder's view models composed English on the server** (`BookingTexts`, for example "Table 1 (2 seats): …").
  To translate them they must carry data instead: ids, numbers, a lower-case status and ISO instants. The text is
  composed in the template.
  - In the prototype, `PendingBookingVM`, `BookingRowVM`, `OccupiedTableVM`, `TableRowVM` and `TablesPageVM` changed.
  - `BookingTexts.java` is gone, and `ReservationUiTest` changed.
  - This is a Scaffolder change, and it must be in the Scaffolder issue.
- Plurals work: `1 Person` / `2 Personen`, `{$persons :integer}` with `.match`.
- German times from the server's instants: `20:16:00 Müller …, 1 Person: Tisch 1 seit 20:16:01`.
- Side effect: English times now follow the browser's locale too, where before they were fixed by the server.
- The templates and the view models are the same in both UIs. The htmx + Hono patch applied to Hono in front unchanged,
  after renaming `hh` to `hif`.

## 4. Generation (#75)

- **Hibernate Validator ships an empty `ValidationMessages_en.properties`.** Stage 1 must merge each language over the
  root file (the root file first). Otherwise English loses every message.
- **The gaps are noisy.** Hibernate Validator's `de` lacks 11 codes and its `fr` lacks 38. Warning about every gap
  buries the project's own gaps. Warn only for codes from `src/main/messages/`, and fill Hibernate Validator's gaps
  silently.
- **`HtmxHonoConventionsTest` pins the `typecheck` script**, so the `message-codes.ts` generator cannot be added to it.
  It runs as `pretypecheck`. In the Scaffolder it could also be an `exec-maven-plugin` step, as decided for `tta-i18n`.
- An esbuild plugin with the virtual module `virtual:i18n` works as stage 2 for htmx + Hono. It gives the manifest,
  English inline, and the other languages as hashed files. For Hono in front, stage 2 sits in `build.ts`.
- `message-codes.ts` with parameter types read from MF2 annotations catches a misspelt code and a missing parameter in
  `tsc`.

## 5. MessageFormat 2 (#73)

- Use `new MessageFormat(tag, source, {functions: DraftFunctions, bidiIsolation: "none"})`:
  - `:datetime`, `:date` and `:time` are **draft functions** in `messageformat` 4.1.0. Without `DraftFunctions` they fail.
    The option for seconds is `:time precision=second`.
  - Without `bidiIsolation: "none"`, every placeholder is wrapped in U+2068/U+2069. Those marks break text matching in
    tests and copied text.
- A missing variable renders as `{$x}` and calls `onError`. That is a good fallback for a bug.

## 6. Bundle size (htmx + Hono)

| | Minified | gzip |
|---|---|---|
| Bundle before | 15,427 B | 5,346 B |
| Bundle with i18n | 48,093 B | 15,313 B |

The growth is about 32 kB minified and 10 kB gzip. Of the 48 kB, `messageformat` is 22,897 B, the app 16,968 B and the
English catalog 6,574 B. The English catalog includes Hibernate Validator's messages, most of which a project never uses.

## 7. Hono in front: two surprises

- **`contextStorage` and two copies of hono.** `infra/i18n.ts` lives in inbound-http-json-vm. That module has its own
  `node_modules/hono`, separate from ui-hono's. Importing `getContext` there reads a different `AsyncLocalStorage`, and
  the language is lost.
  - The prototype injects a getter instead: `useCatalogs(catalogs, requestLanguage)`. `i18n.ts` then imports nothing
    from hono.
  - The alternative is to dedupe hono. The Scaffolder must pick one.
- **The browser needs a few texts.** The browser's error banners (`error-rules.ts`) show `common.error.forbidden`,
  `.server`, `.request` and `.unexpected`. #69 did not cover these, because it put all translation on the Front server.
  - The prototype embeds their MF2 sources, in the request's language, in a hidden `data-messages` attribute. A small
    `text(code, params)` replaces `{$status}`, with no MF2 runtime in the browser.
  - This works only while those messages stay simple.
  - `HonoInFrontConventionsTest.no_raw_html_from_view_model_data` forbids `raw()`, so the JSON goes through `html```
    escaping into an attribute, not into a `<script>`.
- The Front server's own error texts became codes too: `common.error.answered`, `.render` and `.unreachable`.

## 8. Not tried

- Problem details from validation: they need the violation codes from scaffolder#76.
- Dev mode reloading on a changed message file. The plugin and `--include` are in place, but this was not tested.
- Testing per language: the map's other open item.
