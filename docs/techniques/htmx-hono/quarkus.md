# htmx + Hono with Quarkus

How the [htmx + Hono Technique](README.md) is realised with Quarkus and Maven. A project the tta Scaffolder made with `ui=htmx-hono` (`htmx-hono=true` before 2.0.0) has all of this in its module `inbound-http-json-vm`; the Java side of that module is on [HTTP JSON view models with Quarkus](../../technologies/http-json-vm/quarkus.md).

## Where the files are

The TypeScript lives in `src/main/java`, next to the Java of its slice:

| Path (under `src/main/java/<pkg>/`) | Holds |
|---|---|
| the root package itself | `main.ts` (the bundle's entry), `routes.ts` (joins the slices' route tables) |
| `cross/htmlrender/infra/` | `hx-hono.ts` (the extension), `render.ts`, `route-types.ts`, `route-helpers.ts`, `api-client.ts` (`urlOnly`, `basePath`), `hx-ui-events.ts` (the extension of the Push channel), `form-problems.ts` (the extension that shows a form's problem details on its fields), `page-table.ts` (the extension that fills the Menu and the main area); `Shell` and the Page table's classes ([The static shell](../../technologies/http-json-vm/quarkus.md#the-static-shell)); `BundleCaching` and `BundleVersionFilter` ([Version skew](#version-skew)); `UiEventsSSE` and `UiChannelOpened` ([Server push with Quarkus](../server-push/quarkus.md)) |
| `cross/htmlrender/app/` | `api.ts` (the bound helpers and API clients), `pages.ts` (the Page table, [Pages and navigation](README.md#pages-and-navigation)), `UiRouteName`, `UiEventName`, `UiPage`; with OpenAPI `UiRouteName` and `UiPage` go, and `PageReceiver` is here ([with OpenAPI](../../technologies/http-json-vm/openapi.md#page-urls)) |
| `cross/htmlrender/generated/types/` | `vm-types.d.ts`, `web-api.ts`, `ui-pages.ts`; generated, git-ignored |
| `feature/<x>/` | `<x>-<component>.ts` templates and `<x>-routes.ts` (the slice's route table) beside the `*VM` records and Receivers |
| `cross/devreload/` | `JsBundleWatcher` |

The route tables, as the Scaffolder generates them since 2.3.0 ([PR 137](https://github.com/svene/2026-11-29_tta-scaffolder/pull/137)); before, `routes.ts` in `cross/htmlrender/app/` held every route and imported the templates of every feature, and `main.ts` was there too:

```ts
// feature/order/order-routes.ts
export const orderRoutes = {
	KitchenPage: {url: () => nameUrl("KitchenPage"), render: KitchenPage},
	// … the slice's other routes
} satisfies Partial<Record<UiRouteName, RouteDefinition>>;

// routes.ts
export const routes = {
	...reservationRoutes,
	...orderRoutes,
} satisfies Record<UiRouteName, RouteDefinition>;
```

ArchUnit does not see TypeScript, so a conventions test, `typescript_imports_respect_the_slices`, applies the [slice rules](../../architecture/README.md#slices) to its imports: no slice imports another feature slice, nor a file outside the slices. Hono in front and Hono behind have the same route tables and the same test.

The shell's source is `src/main/shell/index.html`. It is outside `src/main/resources`, because Maven, an IDE or Quarkus dev mode would copy it over the built one, without the bundle's hash. The build writes the shell that is served to `target/classes/shell/index.html`, outside `META-INF/resources`, so it has no URL of its own. Static resources, under `src/main/resources/META-INF/resources/`: `css/bulma/1.0.4/bulma.min.css`, `js/htmx/4.0.2/htmx.js`, `js/htmx/4.0.2/ext/hx-sse.js`.

The types the helpers rest on:

```ts
// route-types.ts
export type HtmlResult = ReturnType<typeof html>;
export type RouteDefinition = {url: (...args: any[]) => string; render: (vm: any) => HtmlResult};

// main.ts
registerHonoExtension(routes);
registerFormProblemsExtension();
registerUiEventsExtension();
registerPageTableExtension(…); // per page of pages.ts: its path, its title, its Component route URLs
```

`routeHelpers<RouteName, EventName>()` returns `nameUrl(name)` (`${basePath}uiroute/${name}`), `nameIdUrl(name, id)` (adds `?id=` with the id URI-encoded) and `eventName(name)`, which returns its argument and exists for the type check.

## The bundle

`package.json` of the module:

| Script | Command |
|---|---|
| `typecheck` | `tsc --noEmit` |
| `build` | `node bundle.mjs` |
| `watch` | `node bundle.mjs --watch` |

`bundle.mjs` calls esbuild's API, since the shell is written by a plugin and esbuild's command line takes none:

- **The bundle**: entry `main.ts` in the root package, an IIFE for the browser with a source map, minified except in watch mode, written as `target/classes/META-INF/resources/js/hono/hx-hono-<hash>.js` (`entryNames: "[name]-[hash]"`).
- **Old bundles go first**: the script empties `js/hono/` before it builds. Each build has another file name, so nothing would overwrite the old ones, and they would end up in the jar.
- **The shell comes last**: after each build the plugin `write-shell` reads `src/main/shell/index.html`, replaces `"/js/hono/hx-hono.js"` with the hashed name, and writes the result to `target/classes/shell/index.html` if it changed. The build fails if the source does not load that script exactly once. In watch mode an edit of the shell rebuilds too.
- **The Message catalogs**, with [i18n](../i18n/quarkus.md#htmx--hono-the-catalog-in-the-browser): a second plugin writes each language's catalog to `target/classes/META-INF/resources/i18n/<tag>-<hash>.json` and gives the bundle English and the list of those names as the module `virtual:i18n`. The JSON files are watched, so a changed text rebuilds too.

Dependencies: `hono` 5.0.1; dev: `esbuild` 0.28.2, `typescript` 7.0.2. `tsconfig.json`: `strict`, target `es2022`, module `esnext`, `moduleResolution: bundler`, `noEmit`, `skipLibCheck`, include `src/main/java/**/*.ts`. Hono 5 ships ESM only and needs `moduleResolution` `bundler`, `node16` or `nodenext`; `bundler` already fits.

The bundle is written into `target/classes`, so it is a build output, never committed, and lands in the jar like any resource. Maven runs `typecheck` and then `build` in `process-classes`, after the TypeScript generation ([Node in the Maven build](../../technologies/http-json-vm/quarkus.md#node-in-the-maven-build)). Set `quarkus.http.enable-compression=true` to serve it gzipped.

`.gitignore` holds `generated/`, `node/` and `node_modules/` (row 15).

## Version skew

The [rules](README.md#version-skew) as the Scaffolder generates them since 1.5.0:

- **The hash** is esbuild's, in the bundle's file name ([The bundle](#the-bundle)). `hx-hono.ts` reads its own from `document.currentScript.src`, which is there only while the script first runs. On the server, `Shell.bundleVersion()` reads it from the bundle's name in the built shell: once, and in dev mode on every call.
- **`BundleCaching`** (`cross.htmlrender.infra`, `@Observes Router`) adds `Cache-Control: public, immutable, max-age=31536000` to `/js/hono/hx-hono-<hash>.js` and its source map; Quarkus still serves the file. Only a `200`, `206` or `304` gets it: a cached `404` would outlive its cause. The shell gets `Cache-Control: no-cache` from `PageReceiver`. With [i18n](../i18n/quarkus.md#htmx--hono-the-catalog-in-the-browser) it covers the Message catalogs, `/i18n/<tag>-<hash>.json`, the same way.
- **`BundleVersionFilter`** (a JAX-RS `ContainerResponseFilter`) sets `TTA-Bundle` on each answer to a request with `HX-Request: true`, unless the answer is `text/html`, the shell. It goes by the header, not by the path: an Action's URL looks like any other, and an old page may ask for a route that is gone.
- **`hx-hono.ts`** compares in `htmx_before_response`. On a mismatch it returns `false`, so htmx uses nothing of the answer, drops the `HX-Trigger`, and either follows the answer's `HX-Redirect` or `HX-Location` as a full page load or reloads. The loop guard is the `sessionStorage` key `tta-bundle-loaded-for-<hash>`.

To bring an older project up to date by hand: move `src/main/resources/shell/index.html` to `src/main/shell/index.html`, and rename the setting `dev-reload.bundle`, if set, to `dev-reload.shell`.

## Dev reload

`./mvnw quarkus:dev -pl app-server -am` in one terminal, `npm run watch` in `inbound-http-json-vm` in another. Java changes need nothing more: Quarkus dev mode restarts on the next request. For the bundle, `cross.devreload`:

- **`JsBundleWatcher`** (`@IfBuildProfile("dev") @ApplicationScoped @Startup`): `@Scheduled(every = "1s")` reads the built shell's modification time and broadcasts the UI event `DevReload` on the [Push channel](../../../GLOSSARY.md#ui) when it changed, with that time as the id. It also does so when a page opens the channel (`@Observes UiChannelOpened`), so a page that missed the change reloads after its reconnect. It watches the shell because the build writes it last, and the bundle has another name each time. The path is `dev-reload.shell`, by default `../inbound-http-json-vm/target/classes/shell/index.html`, relative to the dev-mode working directory `app-server`.
- **The `hx-ui-events` extension** reloads the page when the id differs from the first one it got ([Server push with htmx: Dev reload](../server-push/htmx.md#dev-reload)).

`JsBundleWatcher` must be dev-only (row 13). It needs `quarkus-scheduler` in the module; the channel needs `quarkus-reactive-routes`.

## Testing

`HtmxHonoConventionsTest` in `app-server` (from tta 0.7) checks the build rows of [What enforces them](README.md#what-enforces-them) by reading the module's files. It also checks [Pages and navigation](README.md#pages-and-navigation): the Menu's links are boosted, pages and Menu come from the Page table, no Component route URL is pushed, and the Push channel is opened once, on a preserved element. The type check fails `mvn verify`. Browser tests: [End-to-end testing with Quarkus](../e2e-testing/quarkus.md).

[Version skew](#version-skew):

- **`ShellUnitTest`**, in the module: the built shell names the one bundle there is.
- **`BundleTest`**, in `app-server`: the bundle's cache headers, and that a `404` is not cached for good. `PagesTest` checks the shell's `no-cache`.
- **`BundleVersionTest`**, in `app-server`: a Component route, an Action, invalid input, an unknown route and an unknown Action carry `TTA-Bundle`; a Page URL and the JSON API do not.
- **`new-version.spec.ts`**, Playwright: what the open page does on a mismatch ([Testing](README.md#testing)).

## The hono repo's variant

The hono repo (Quarkus 3.32.4, htmx 4.0.0, hyperscript 0.9.93, `hono` ^4.13.5, esbuild 0.28.2) built the browser side outside Maven:

- **Files.** All TypeScript in one package, `dev/svenehrke/demo/inbound/web/`: `hx-hono.ts` (the extension and the bundle's entry in one), `render.ts`, `route-types.ts`, `routes.ts`, `jtsperson.ts` and one file per person template (`personpage.ts`, `persontable.ts`, `personrow.ts`, `persondetailrow.ts`, `persondetails.ts`, `persondetailscard.ts`, `personedit.ts`). `tsconfig.json` set only `strict`.
- **Build.** `npm run build`: esbuild, IIFE, into `src/main/resources/META-INF/resources/js/hono/hx-hono.js`, git-ignored. `npm run build:prod` added `--minify` and had to run before `mvn package`. esbuild does no type check, so nothing in the build caught a missing route.
- **Watch.** `npm run watch` ran `watch.ts` with Bun: a recursive `fs.watch` on `src/main/java` that rebuilt on a `.ts` change, debounced 200 ms.
- **Reload.** A `JsBundleWatcher` like the one above, and a `DevReloadSSE` with a stream of its own for the reload event; its `js/dev.js` reloaded on the event and logged to the console. The browser cached `hx-hono.js` hard, so a change sometimes needed Ctrl+Shift+R.
- **Shell.** `index.html` loaded Bulma 1.0.4, `htmx.org/4.0.0`, `hx-hono.js`, hyperscript, then, deferred, `main.js` (an Alpine store for dark mode), `dev.js` and Alpine 3.16.3, plus Google Material Icons. A Bulma hero `is-link` header carried a dark-mode toggle; `#app` had `hx-target="#app" hx-swap="innerHTML"`.

The tta Scaffolder replaced each of these; why is in the Technique's [How it got here](README.md#how-it-got-here).

## Sources

See the [Technique](README.md#sources). Files: the tta Scaffolder's [htmx-hono templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/htmx-hono) @60e0702 (`package.json`, `tsconfig.json`, `cross/devreload`, `dev-reload.js`, `index.html`), and for the shell, the Page table and `page-table.ts` those of [1.4.0](https://github.com/svene/2026-11-29_tta-scaffolder/tree/v1.4.0/src/main/resources/templates/htmx-hono), for `bundle.mjs` and the version-skew classes those of [1.5.0](https://github.com/svene/2026-11-29_tta-scaffolder/tree/v1.5.0/src/main/resources/templates/htmx-hono); the hono repo @5b8da7f: [package.json](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/package.json), [watch.ts](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/watch.ts), [static resources](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/tree/5b8da7f/src/main/resources/META-INF/resources).
