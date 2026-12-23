# Jablona with Quarkus

How Quarkus and Maven realise [Jablona](README.md). The facts come from the prototype of 2026-12-23 ([findings](https://github.com/svene/2026-12-06_tta/blob/prototype/jablona/prototypes/jablona/FINDINGS.md)), on Quarkus 3.40.2.1 and Java 25; the Scaffolder does not generate this Technique yet ([svene/2026-11-29_tta-scaffolder#109](https://github.com/svene/2026-11-29_tta-scaffolder/issues/109)).

## Where things are

| Place | Holds |
|---|---|
| `inbound-http-json-vm`, `feature.*` | `X.jablona`, next to `XVM.java` and the feature's `*UiReceiver` |
| `inbound-http-json-vm`, `cross.htmlrender.infra` | `HtmlRenderFilter` (the filter pair), `HtmlRenderer`, `UiComponent`, `UiPageReceiver`, `ActionUrl`, `Shell.jablona` |
| `inbound-http-json-vm`, `cross.htmlrender.app` | the enums `UiRouteName`, `UiEventName` and `UiPage`, the Page table |
| `inbound-http-json-vm`, resources | `htmlrender/`, the two static error pages; with i18n `messages/<tag>.json` |
| `ui-browser` | the browser bundle, htmx and the CSS; Node builds them |
| `app-server` | packages the assets of `ui-browser` into the jar |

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

`UiRouteReceiver` collects the routes of all features at startup. A route served twice, or by nobody, fails the boot.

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

| Change | Shows |
|---|---|
| a template | after a reload, 2 to 3 s after saving |
| a message | after a reload, if its file is in `quarkus.live-reload.watched-resources`, one entry per language |
| a new Message code | after a restart of dev mode, since Maven generates `Msg` |
| a **new** template or class in `inbound-http-json-vm` | after a restart of dev mode, a [Quarkus bug](https://github.com/svene/2026-11-29_tta-scaffolder/issues/79) that affects every new class outside `app-server` |

## Native image

Jablona's own example runs as a native image without configuration, and so do the messages of `tta-i18n-runtime` in its tests. A whole TTA project was not tried.

## Sources

- The [prototype](https://github.com/svene/2026-12-06_tta/tree/prototype/jablona/prototypes/jablona) and its [findings](https://github.com/svene/2026-12-06_tta/blob/prototype/jablona/prototypes/jablona/FINDINGS.md), and [Jablona](https://github.com/svene/jablona) 0.1.0.
- The [report on the small fixes](https://github.com/svene/2026-12-06_tta/issues/93#issuecomment-7981673809) in #93, for the native image.
