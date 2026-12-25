# Jablona

A [Technique](../../../GLOSSARY.md#the-architecture): the browser side of [HTTP with JSON view models](../../technologies/http-json-vm/README.md), rendered in the system's own server by templates written in Java. [Jablona](https://github.com/svene/jablona) is Java with one addition, the expression `` html`…${…}…` ``, after the `html` helper of Hono. The build translates a template to a Java class, and the compiler checks the rest.

This page has the rules; [Jablona with Quarkus](quarkus.md) has how Quarkus and Maven realise them. Why it exists next to the Hono approaches: [ADR 0013](../../adr/0013-jablona.md). Which one fits: [Choosing a UI approach](../choosing-a-ui.md).

**Status:** a prototype confirmed the design on 2026-12-23. The Scaffolder generates it since 2.0.0 (`--ui jablona`, [svene/2026-11-29_tta-scaffolder#109](https://github.com/svene/2026-11-29_tta-scaffolder/issues/109)), also with [OpenAPI](../openapi/README.md) and [end-to-end tests](../e2e-testing/README.md).

## What it is

The behaviour towards the browser is that of [Hono behind](../hono-behind/README.md). Only the place of the templates differs: there is no Render server, and rendering is a method call.

```mermaid
sequenceDiagram
    participant B as browser (htmx)
    participant F as filter pair
    participant R as Receiver
    participant T as templates
    B->>F: GET /restaurant (a Page URL), Accept: text/html
    F->>R: the same request, Accept: application/json
    R-->>F: Page envelope
    F->>T: View models
    T-->>F: HTML
    F-->>B: HTML
    B->>R: POST /tables/4/orders (an Action)
    R-->>B: 204, HX-Trigger: OrderPlaced
```

A template is a class with static methods. It takes a [View model](../../../GLOSSARY.md#ui) and returns `Html`:

```java
final class KitchenOrders {

static Html render(KitchenOrdersVM vm) { return html`
	<div id="kitchen-orders" hx-get="${UiRouteName.KitchenOrders.url()}" hx-trigger="${OrderPlaced} from:body">
		${vm.items().isEmpty()
			? html`<p>${Msg.orderKitchenEmpty()}</p>`
			: html`<ul>${each(vm.items(), line -> html`<li>${line.item()}</li>`)}</ul>`}
	</div>
`; }
}
```

`${…}` holds any Java expression. There is no template language to learn, and no list of functions a template may use.

## Where it sits in TTA

- **The system's inbound module** (`inbound-http-json-vm`) holds everything: View models, Component routes, Actions, templates, the filter pair, the page assembly and two static error pages. A template lives in its feature slice, next to the Receiver and the View model.
- **The browser code** (the error rules, Form problems, UI events, the language switcher) is a few plain JavaScript files in the same module, served as they are. It holds no template and no text.
- **The core** and the outbound modules do not change. There is no new [Technology](../../../GLOSSARY.md#the-architecture).

## Rules

### HTML, JSON and pages

These are the rules of Hono behind, with "the templates" for "the Render server":

- [HTML or JSON](../hono-behind/README.md#html-or-json): the same URL answers HTML to a caller that asks for `text/html` by name, and the JSON [Envelope](../../../GLOSSARY.md#ui) to everybody else. **The Receivers answer Envelopes and know nothing of HTML.** Jablona could be returned from a Receiver directly; in TTA it is not, so that the JSON wire tests stay.
- [Pages](../hono-behind/README.md#pages): page or fragment, `/`, the [Menu](../../../GLOSSARY.md#ui), and access rules on a Page URL.
- [Caching](../hono-behind/README.md#caching): `Cache-Control: private` and `Vary`.

### Templates

- **A Receiver pairs its route with its View model and its template**, in one place, so a template for another View model does not compile.
- **A template uses only its own slice and the cross slices.** Templates are classes, so the architecture tests that check the slices see them. A part of another slice loads itself by its route name, as in [Page parts from several slices](../hono-behind/README.md#page-parts-from-several-slices).
- **No template calls a Handler** or reads anything but its View model, the texts and the names below.
- **Names come from Java**: route URLs and [UI events](../../../GLOSSARY.md#ui) from their enums, an [Action](../../../GLOSSARY.md#ui)'s URL from its Receiver. None is written out as text.
- **`raw(…)` is forbidden.** It inserts a value unescaped, in every place. The prototype needed it nowhere.
- **More logic than a choice or a loop goes into a Java method**, on the View model or next to the template.

### Escaping

Jablona escapes a value for the place it stands in: text, attribute, URL, JavaScript, CSS. Where no safe form exists, the build fails or the value is refused. The [rules per place](https://github.com/svene/jablona/blob/v0.1.0/README.md#escaping) are in its README. This is stricter than Hono, which escapes everything as text.

### Failure

There is no second process that can fail, so the `503` cases of Hono behind do not exist.

| What happens | Status | htmx request | Full page load |
|---|---|---|---|
| a template throws | `500` | problem details, so the banner shows | the static `5xx` page |
| the Receiver answers a `5xx` | kept | its problem details | the static `5xx` page |
| the Receiver answers a `4xx`, except `401` and `403` | kept | its problem details | the static `4xx` page |
| `401`, `403`, a redirect | kept | untouched | untouched |

**A template that never ends, or fills the memory, does so in the system's own process.** No timeout protects it, as one does with a Render server.

### Language

With [i18n](../i18n/README.md), text is translated where the templates run ([ADR 0010](../../adr/0010-message-codes-translated-where-templates-run.md)), and here that is the system's server. Without i18n, this section does not apply.

- **Only rendering knows a language.** The filter pair chooses it from the `lang` cookie and `Accept-Language` and renders inside it. Receivers, View models and the core know none, as in the other approaches.
- **A text is a method** per [Message code](../../../GLOSSARY.md#messages), generated from the English catalog: `Msg.orderKitchenLine(Msg.item(…), Msg.quantity(…))`. An unknown code, and a missing or swapped parameter, do not compile.
- **Problem details for an htmx request get their `text` in the filter pair**, from the same catalogs. There is no detour and no timeout.
- **The JSON stays as it is**: codes and data, English `detail`.

### Security

- **The system authenticates and authorises**, and is the only origin the browser talks to. There are no forwarded headers to rebuild.
- **The browser receives only what is rendered**, but the same URL answers the whole View model as JSON to the same user. A View model holds only what its user may see.

### Deployment

One process on a plain JDK. The templates are part of the system, so version skew does not arise. No Node, in the build neither; only the optional [end-to-end tests](../e2e-testing/README.md) need it. The Scaffolder generates no Kubernetes example for it: that is for the UIs with two servers.

## Applying it to a new feature

The system's side is as for [HTTP with JSON view models](../../technologies/http-json-vm/README.md#applying-it-to-a-new-feature). Then:

1. Write the template next to the View model.
2. Pair the route, the View model and the template in the feature's `*UiReceiver`.
3. For a page the user can navigate to, add an entry to the [Page table](../../../GLOSSARY.md#ui): its path, title and Component routes.
4. With i18n, add its texts to the catalogs.

The filter pair does not change.

## Testing

- **The wire**: the tests ask for no HTML, so they get JSON. Moving from Hono behind changed none of them.
- **The rendering**, on the running system: page or fragment, the language, the headers, and every row of the [failure table](#failure).
- **The conventions the compiler cannot see**, by a test that reads the templates: no `raw`, no URL or event name written out, an Action's method exists and has the attribute's verb, a form's fields are the parameters of its Action, `hx-sync` on a component that re-fetches on UI events.
- **End to end** ([End-to-end testing](../e2e-testing/README.md)): the specs of the other server-rendered approaches.

## Trade-offs

Against [Hono behind](../hono-behind/README.md), from the prototype, which replaced the Render server of a generated project:

- **One process instead of two**: no second image, no `503` between them, one log.
- **One compiler** checks the template, its View model and its texts. No TypeScript types are generated from Java.
- **No Node in the build**, and the price of it: nothing type-checks or minifies the browser scripts. They are a second version of the TypeScript the Hono approaches bundle, so a fix goes into both.
- **The markup moves almost line by line**, and only the `${…}` are rewritten. The way back to Hono, or to the browser, is the same work again.
- **15 MB more with i18n**: ICU4J, for the messages. The application grew from 21.6 to 36.8 MB, and the Node process with its 150 MB image went.
- **No isolation** from a template that never ends.

Against another Java template engine (Qute, JTE):

- **We maintain Jablona ourselves**: the library, its build plugin and its editor support. Qute and JTE are maintained by others and widely used.
- **The IntelliJ plugin is a prototype.** Without it, a template is plain text in the editor.
- **What it gives** is the style: markup with plain Java in place, nested as in Hono. A comparison with JTE in a TTA project was not made. The translation code would be needed with any of them.

Not tried: a native image with Kafka, WebKit, Spring.

## Sources

- The decision and its reasons: [#93](https://github.com/svene/2026-12-06_tta/issues/93#issuecomment-7982795574).
- The prototype on the branch [`prototype/jablona`](https://github.com/svene/2026-12-06_tta/tree/prototype/jablona/prototypes/jablona) ([findings](https://github.com/svene/2026-12-06_tta/blob/prototype/jablona/prototypes/jablona/FINDINGS.md), 2026-12-23): a project of the tta Scaffolder with Hono behind and Validation, whose Render server was replaced by Jablona (then named jhtml). Same as the original: 6,321 HTTP answers, 13,936 texts, and 27 browser steps each in English and German. It is published on the released Jablona 0.1.0 and tta-libs 0.5.0: its 200 tests pass, and the HTTP and browser comparisons were repeated with the same result. The texts were compared before the move; the recorded ones are now a test of tta-libs.
- The Scaffolder's 2.0.0: OpenAPI ([PR 126](https://github.com/svene/2026-11-29_tta-scaffolder/pull/126)), the dev reload ([PR 124](https://github.com/svene/2026-11-29_tta-scaffolder/pull/124)), the native image and Firefox ([PR 127](https://github.com/svene/2026-11-29_tta-scaffolder/pull/127)).
- The Scaffolder's 2.4.0: the browser scripts as plain JavaScript ([PR 138](https://github.com/svene/2026-11-29_tta-scaffolder/pull/138)). Until then they were TypeScript in a module `ui-browser`, built by Node. A published library was the alternative.
- [Jablona](https://github.com/svene/jablona) 0.1.0 and its README.
