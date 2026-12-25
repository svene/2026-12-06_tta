# Jablona with Quarkus

How Quarkus and Maven realise [Jablona](README.md). The facts come from the prototype of 2026-12-23 ([findings](https://github.com/svene/2026-12-06_tta/blob/prototype/jablona/prototypes/jablona/FINDINGS.md)), on Quarkus 3.40.2.1 and Java 25. The Scaffolder generates this Technique since 2.0.0 (`--ui jablona`); where its projects differ from the prototype, the text says so.

## Where things are

| Place | Holds |
|---|---|
| `inbound-http-json-vm`, `feature.*` | `X.jablona`, next to `XVM.java` and the feature's `*UiReceiver` |
| `inbound-http-json-vm`, `cross.htmlrender.infra` | `HtmlRenderFilter` (the filter pair), `HtmlRenderer`, `UiComponent`, `UiPageReceiver`, `ActionUrl`, `Shell.jablona`, `Assets`; [with OpenAPI](#with-openapi) `UiEnvelope` instead of `UiComponent` and `UiPageReceiver` |
| `inbound-http-json-vm`, `cross.htmlrender.app` | the enums `UiRouteName`, `UiEventName` and `UiPage`, the Page table |
| `inbound-http-json-vm`, resources | `htmlrender/`, the two static error pages; with i18n `messages/<tag>.json` |
| `inbound-http-json-vm`, resources, `META-INF/resources/assets/` | the [browser scripts and the CSS](#the-browser-scripts) |

## The Maven build

Templates are in `src/main/java`. Every module with templates needs the library and the plugin, which runs before the compiler:

```xml
<dependency>
  <groupId>io.github.svene</groupId>
  <artifactId>jablona</artifactId>
  <version>0.1.0</version>
</dependency>
```

```xml
<plugin>
  <groupId>io.github.svene</groupId>
  <artifactId>jablona-maven-plugin</artifactId>
  <version>0.1.0</version>
  <executions><execution><goals><goal>translate</goal></goals></execution></executions>
</plugin>
```

For live reload, `app-server` depends on `io.github.svene:jablona-quarkus`; once is enough for all modules.

Line N of an error is line N of the template. A Maven build repeats each error with the template's name; Quarkus dev mode names only the generated `.java` file.

## A route, its View model and its template

`UiComponent` holds the two halves of a Component route, and the compiler checks that they fit:

```java
public record UiComponent<VM>(Function<MultivaluedMap<String, String>, VM> viewModel, Function<VM, Html> template) { … }
```

```java
@Override
public Map<UiRouteName, UiComponent<?>> routes() {
	return Map.of(
		UiRouteName.OrderForm, new UiComponent<>(query -> OrderFormVM.of(table(query.getFirst("id"))), OrderForm::render),
		UiRouteName.KitchenOrders, new UiComponent<>(_ -> kitchen(), KitchenOrders::render));
}
```

`UiRouteReceiver` collects the routes of all features at startup. A route served twice, or by nobody, fails the boot. With OpenAPI there is no such table ([With OpenAPI](#with-openapi)).

## The filter pair

As in [Hono behind with Quarkus](../hono-behind/quarkus.md#the-filter-pair), with these differences:

- **The response filter is a plain `void` method.** It renders in the same thread and waits for nothing.
- **It gets the Envelope as an object**, before it is written as JSON, so nothing is serialised to render a page.
- **A failed template** is logged as `RENDER_FAILED` with the path the browser asked for.

Page URLs work as [there without OpenAPI](../hono-behind/quarkus.md#page-urls-without-openapi): the request filter forwards them to an internal `UiPageReceiver`, which answers `404` from outside.

## Action URLs

```java
<form hx-post="${actionUrl(OrderActionReceiver.class, "place", vm.table())}" hx-swap="none">
```

`actionUrl` builds the URL from the Receiver's `@Path`s. The method's name is a string, so the compiler does not notice a misspelt one; the convention test does.

## The browser scripts

Since the Scaffolder 2.4.0 there is no build step for them: Quarkus serves the files under `META-INF/resources/assets/` as they are. In `js/` are htmx, its `hx-sse` extension and four scripts of the project: `error-rules.js`, `form-problems.js`, `hx-ui-events.js` and `language-switcher.js`. `Shell.jablona` loads them in this order and not deferred, so the extensions are registered before htmx processes the page.

`Assets` makes the URLs and sets the caching:

```java
<script src="${assets.url("js/error-rules.js")}"></script>  // /assets/js/error-rules.js?v=<hash of the content>
```

- **Under its current hash** a file is `public, immutable` for a year: a changed file has a new URL.
- **Under any other URL**, without a hash or with that of another version, it is `no-cache`. During a deployment, a second instance may be asked for the other version.
- **Only an answer that has the file gets the header**: a cached `404` would outlive its cause.
- **A file that does not exist** fails the rendering, not only the request for it.

## With OpenAPI

Not in the prototype; the Scaffolder's projects have it. The spec is that of [Hono behind with OpenAPI](../../technologies/http-json-vm/openapi.md#with-hono-behind): a path per page with its Page envelope, a Contract per Receiver, an Envelope record per route. What the TypeScript compiler checks there needs an answer in Java:

| Question | Answer |
|---|---|
| which template renders a route | each Envelope record names it, in `render()` of the interface `UiEnvelope`. A template for another View model does not compile; an Envelope that is no `UiEnvelope` fails `JablonaConventionsTest` |
| a route's URL | still `UiRouteName.X.url()`. `UiRouteNameTest` compares the enum with the spec's `/uiroute/` paths, and checks that a template gives an id exactly where the spec has one |
| the pages, their titles and the Menu's order | the enum `UiPage`: name, path and a method of `Msg`. `UiPageTest` compares names and paths with the spec |
| an Action's URL | `actionUrl(OrderActionContract.class, "place", vm.table())`: the generated Contract has the `@Path`s, the Receiver has none |
| a form's fields | a rule of `JablonaConventionsTest`: they are the `@FormParam`s of the form's Action. It holds without OpenAPI too |
| an `HX-Redirect` target | `UiPageTest`: each one in the spec is a page |

```java
public record KitchenOrdersEnvelope(String route, KitchenOrdersVM vm) implements UiEnvelope {

	public KitchenOrdersEnvelope(KitchenOrdersVM vm) { this("KitchenOrders", vm); }

	@Override
	public Html render() { return KitchenOrders.render(vm); }
}
```

**For a native image a Contract has to be registered for reflection**, since `actionUrl` reads its `@Path`s that way. So its Receiver has `@RegisterForReflection(targets = OrderActionContract.class)`. `JablonaConventionsTest` fails when a template names a Contract without it, and `actionUrl` throws when it does not find the method. Before the Scaffolder 2.4.1 the forms of a native image had an empty `hx-post` ([#139](https://github.com/svene/2026-11-29_tta-scaffolder/issues/139)).

**`UiRouteName` stays in a cross slice**, although the Contracts have the paths: a template may load a part of another feature, whose Contract it must not name.

**One gap**: for an htmx request a violation gets a `text`, which the spec's `ProblemDetailError` does not have. `HtmlRenderTest` leaves that one request out of the Contract test, as Hono behind's does.

## i18n

What the catalogs are and how they are built and served in Java: [i18n with Quarkus: Jablona](../i18n/quarkus.md#jablona-the-catalogs-in-the-system). The filter renders inside the User's language:

```java
UserLanguage language = Msg.LANGUAGES.choose(langCookie, acceptLanguage); // both may be null
Html html = Texts.in(language, () -> renderer.render(envelope, fragment));
```

`Msg` and `Texts` throw outside `Texts.in`, so a Receiver that tries to translate fails.

## Tests

Against a project with Hono behind:

- **Unchanged**: the JSON wire tests.
- **`HtmlRenderTest`** covers the rendering on the booted system, without a stub of a Render server.
- **`JablonaConventionsTest`** replaces the convention test of the TypeScript templates. It finds attributes with regular expressions, the weakest part of it: Jablona does not offer a parsed template to tests.
- **`ArchitectureTest`** needs no change: it checks the translated templates like any other class.

## The dev loop

```sh
./mvnw compile quarkus:dev -pl app-server -am
```

`compile` is needed, since Maven generates code that dev mode does not.

In a project of the Scaffolder the open page reloads by itself; the prototype needed a reload by hand.

| Change | Shows |
|---|---|
| a template, or an existing Java class of any module | by itself, within a few seconds |
| a message | the same, if its file is in `quarkus.live-reload.watched-resources`, one entry per language |
| a script or stylesheet in `META-INF/resources/assets/` | the same, since `quarkus.live-reload.watched-resources` has `META-INF/resources/assets/**` |
| a new Message code or language | after a restart of dev mode, since Maven generates `Msg` |
| a **new** template or class in `inbound-http-json-vm` | after a restart of dev mode, a [Quarkus bug](https://github.com/svene/2026-11-29_tta-scaffolder/issues/79) that affects every new class outside `app-server` |

Quarkus looks for changes only when a request comes in, at most every 2 s. So something has to send one:

```mermaid
sequenceDiagram
    participant P as open page
    participant D as QuarkusDevReload (dev profile only)
    participant Q as Quarkus dev mode
    loop twice a second, while a page has the push channel open
        D->>Q: GET /dev-reload
    end
    Q->>Q: something changed: restart
    Q--xP: the push channel closes
    P->>Q: opens the channel again
    Q-->>P: DevReload, id = the time of this start
    P->>P: another id than before: reload
```

`DevReload` is the UI event of [Server push](../server-push/htmx.md#dev-reload). Two limits: while something does not compile and a page is open, the log repeats the error about every 2.5 s; and after a failed start of the application, the page has to be reloaded by hand.

## Native image

A generated project with Validation builds as a native image without any change. Compared with its JVM build, by hand and once:

- 6,321 HTTP answers are the same: pages, fragments, JSON, errors, seven language settings.
- 27 of 27 browser steps are the same, in English and in German, push included.
- It starts in 0.017 s instead of 1.6 s.

`-Dnative` alone does nothing, since the projects have no such Maven profile:

```sh
./mvnw package -DskipTests -Dquarkus.native.enabled=true -Dquarkus.native.container-build=true
```

With Validation and OpenAPI it was compared the same way for 2.4.1: pages, fragments, JSON, form posts and problem details, in English and German, are the same. The push channel was not compared there. Kafka was compared in a native image only without an HTML UI ([Kafka with Quarkus: Native image](../../technologies/kafka/quarkus.md#native-image)).

## Sources

- The [prototype](https://github.com/svene/2026-12-06_tta/tree/prototype/jablona/prototypes/jablona) and its [findings](https://github.com/svene/2026-12-06_tta/blob/prototype/jablona/prototypes/jablona/FINDINGS.md), and [Jablona](https://github.com/svene/jablona) 0.1.0.
- The Scaffolder's [PR 124](https://github.com/svene/2026-11-29_tta-scaffolder/pull/124) (dev reload), [PR 126](https://github.com/svene/2026-11-29_tta-scaffolder/pull/126) (OpenAPI) and [PR 127](https://github.com/svene/2026-11-29_tta-scaffolder/pull/127) (native image, Firefox), released in 2.0.0; [PR 138](https://github.com/svene/2026-11-29_tta-scaffolder/pull/138) (plain JavaScript), released in 2.4.0; [PR 141](https://github.com/svene/2026-11-29_tta-scaffolder/pull/141) (native image with OpenAPI), released in 2.4.1.
- The [report on the small fixes](https://github.com/svene/2026-12-06_tta/issues/93#issuecomment-7981673809) in #93, for the native image.
