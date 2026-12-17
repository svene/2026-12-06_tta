# htmx + Hono with Quarkus

How the [htmx + Hono Technique](README.md) is realised with Quarkus and Maven. A project the tta Scaffolder made with `htmx-hono=true` has all of this in its module `inbound-http-json-vm`; the Java side of that module is on [HTTP JSON view models with Quarkus](../../technologies/http-json-vm/quarkus.md).

## Where the files are

The TypeScript lives in `src/main/java`, next to the Java of its slice:

| Path (under `src/main/java/<pkg>/`) | Holds |
|---|---|
| `cross/htmlrender/infra/` | `hx-hono.ts` (the extension), `render.ts`, `route-types.ts`, `route-helpers.ts`, `api-client.ts` (`urlOnly`, `basePath`), `hx-ui-events.ts` (the extension of the Push channel), `form-problems.ts` (the extension that shows a form's problem details on its fields), `page-table.ts` (the extension that fills the Menu and the main area); `Shell` and the Page table's classes ([The static shell](../../technologies/http-json-vm/quarkus.md#the-static-shell)); `UiEventsSSE` and `UiChannelOpened` ([Server push with Quarkus](../server-push/quarkus.md)) |
| `cross/htmlrender/app/` | `main.ts` (the bundle's entry), `routes.ts` (the route table), `api.ts` (the bound helpers and API clients), `pages.ts` (the Page table, [Pages and navigation](README.md#pages-and-navigation)), `UiRouteName`, `UiEventName`, `UiPage`; with OpenAPI `UiRouteName` and `UiPage` go, and `PageReceiver` is here ([with OpenAPI](../../technologies/http-json-vm/openapi.md#page-urls)) |
| `cross/htmlrender/generated/types/` | `vm-types.d.ts`, `web-api.ts`, `ui-pages.ts`; generated, git-ignored |
| `feature/<x>/` | `<x>-<component>.ts` templates beside the `*VM` records and Receivers |
| `cross/devreload/` | `JsBundleWatcher` |

The shell is `src/main/resources/shell/index.html`, outside `META-INF/resources`, so Quarkus does not serve it under a URL of its own. Static resources, under `src/main/resources/META-INF/resources/`: `css/bulma/1.0.4/bulma.min.css`, `js/htmx/4.0.2/htmx.js`, `js/htmx/4.0.2/ext/hx-sse.js`.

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
| `build` | `esbuild …/cross/htmlrender/app/main.ts --bundle --platform=browser --format=iife --minify --sourcemap --outfile=target/classes/META-INF/resources/js/hono/hx-hono.js` |
| `watch` | the same without `--minify`, plus `--watch=forever` |

Dependencies: `hono` 5.0.1; dev: `esbuild` 0.28.2, `typescript` 7.0.2. `tsconfig.json`: `strict`, target `es2022`, module `esnext`, `moduleResolution: bundler`, `noEmit`, `skipLibCheck`, include `src/main/java/**/*.ts`. Hono 5 ships ESM only and needs `moduleResolution` `bundler`, `node16` or `nodenext`; `bundler` already fits.

The bundle is written into `target/classes`, so it is a build output, never committed, and lands in the jar like any resource. Maven runs `typecheck` and then `build` in `process-classes`, after the TypeScript generation ([Node in the Maven build](../../technologies/http-json-vm/quarkus.md#node-in-the-maven-build)). Set `quarkus.http.enable-compression=true` to serve it gzipped.

`.gitignore` holds `generated/`, `node/` and `node_modules/` (row 15).

## Version skew

As decided ([Version skew](README.md#version-skew)), not yet generated ([svene/2026-11-29_tta-scaffolder#60](https://github.com/svene/2026-11-29_tta-scaffolder/issues/60), [#61](https://github.com/svene/2026-11-29_tta-scaffolder/issues/61)):

- **The build**: esbuild writes `js/hono/hx-hono-<hash>.js` instead of `hx-hono.js`, and the npm build writes that name into `shell/index.html` in `target/classes`. The extension needs the same hash to compare with; how it gets into the bundle (a hash of esbuild's output cannot be inside that output) is left to the Scaffolder.
- **Quarkus serves** the hashed bundle with `Cache-Control: public, max-age=31536000, immutable`, and the shell, at every Page URL, with `Cache-Control: no-cache`.
- **One place sets the header**, `TTA-Bundle: <hash>`, on every answer of the module's Component routes and Actions; a JAX-RS response filter in `cross.htmlrender.infra` is the natural place.
- **A unit test** checks that `index.html` names a bundle file that exists. A Playwright spec checks that a different `TTA-Bundle` causes a reload and that a second mismatch shows the banner.
- **Dev mode**: the dev reload stays; the watch build writes the hashed name and rewrites the shell, and `JsBundleWatcher` watches what it writes. If that does not work with `--watch=forever`, dev keeps `hx-hono.js`, documented.

## Dev reload

`./mvnw quarkus:dev -pl app-server -am` in one terminal, `npm run watch` in `inbound-http-json-vm` in another. Java changes need nothing more: Quarkus dev mode restarts on the next request. For the bundle, `cross.devreload`:

- **`JsBundleWatcher`** (`@IfBuildProfile("dev") @ApplicationScoped @Startup`): `@Scheduled(every = "1s")` reads the bundle's modification time and broadcasts the UI event `DevReload` on the [Push channel](../../../GLOSSARY.md#ui) when it changed, with that time as the id. It also does so when a page opens the channel (`@Observes UiChannelOpened`), so a page that missed the change reloads after its reconnect. The path is `dev-reload.bundle`, by default `../inbound-http-json-vm/target/classes/META-INF/resources/js/hono/hx-hono.js`, relative to the dev-mode working directory `app-server`.
- **The `hx-ui-events` extension** reloads the page when the id differs from the first one it got ([Server push with htmx: Dev reload](../server-push/htmx.md#dev-reload)).

`JsBundleWatcher` must be dev-only (row 13). It needs `quarkus-scheduler` in the module; the channel needs `quarkus-reactive-routes`.

## Testing

`HtmxHonoConventionsTest` in `app-server` (from tta 0.7) checks the build rows of [What enforces them](README.md#what-enforces-them) by reading the module's files. It also checks [Pages and navigation](README.md#pages-and-navigation): the Menu's links are boosted, pages and Menu come from the Page table, no Component route URL is pushed, and the Push channel is opened once, on a preserved element. The type check fails `mvn verify`. Browser tests: [End-to-end testing with Quarkus](../e2e-testing/quarkus.md).

## The hono repo's variant

The hono repo (Quarkus 3.32.4, htmx 4.0.0, hyperscript 0.9.93, `hono` ^4.13.5, esbuild 0.28.2) built the browser side outside Maven:

- **Files.** All TypeScript in one package, `dev/svenehrke/demo/inbound/web/`: `hx-hono.ts` (the extension and the bundle's entry in one), `render.ts`, `route-types.ts`, `routes.ts`, `jtsperson.ts` and one file per person template (`personpage.ts`, `persontable.ts`, `personrow.ts`, `persondetailrow.ts`, `persondetails.ts`, `persondetailscard.ts`, `personedit.ts`). `tsconfig.json` set only `strict`.
- **Build.** `npm run build`: esbuild, IIFE, into `src/main/resources/META-INF/resources/js/hono/hx-hono.js`, git-ignored. `npm run build:prod` added `--minify` and had to run before `mvn package`. esbuild does no type check, so nothing in the build caught a missing route.
- **Watch.** `npm run watch` ran `watch.ts` with Bun: a recursive `fs.watch` on `src/main/java` that rebuilt on a `.ts` change, debounced 200 ms.
- **Reload.** A `JsBundleWatcher` like the one above, and a `DevReloadSSE` with a stream of its own for the reload event; its `js/dev.js` reloaded on the event and logged to the console. The browser cached `hx-hono.js` hard, so a change sometimes needed Ctrl+Shift+R.
- **Shell.** `index.html` loaded Bulma 1.0.4, `htmx.org/4.0.0`, `hx-hono.js`, hyperscript, then, deferred, `main.js` (an Alpine store for dark mode), `dev.js` and Alpine 3.16.3, plus Google Material Icons. A Bulma hero `is-link` header carried a dark-mode toggle; `#app` had `hx-target="#app" hx-swap="innerHTML"`.

The tta Scaffolder replaced each of these; why is in the Technique's [How it got here](README.md#how-it-got-here).

## Sources

See the [Technique](README.md#sources). Files: the tta Scaffolder's [htmx-hono templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/htmx-hono) @60e0702 (`package.json`, `tsconfig.json`, `cross/devreload`, `dev-reload.js`, `index.html`), and for the shell, the Page table and `page-table.ts` those of [1.4.0](https://github.com/svene/2026-11-29_tta-scaffolder/tree/v1.4.0/src/main/resources/templates/htmx-hono); the hono repo @5b8da7f: [package.json](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/package.json), [watch.ts](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/blob/5b8da7f/watch.ts), [static resources](https://github.com/svene/2026-09-03_hypermedia-quarkus-browser-hono/tree/5b8da7f/src/main/resources/META-INF/resources).
