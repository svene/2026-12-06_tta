# HTTP JSON view models with validation

How the [validation Technique](../../techniques/validation/) applies at an [Action](README.md#actions) of the browser UI. The Technique is the same everywhere: untrusted input becomes a domain value only through `parse()`, and the caller switches over the sealed result. Only the invalid branch differs from boundary to boundary. In the browser, the same [Domain constraints](../../../GLOSSARY.md#validation) also check the form before it is sent ([Validation: In the browser](../../techniques/validation/README.md#in-the-browser)). Both checks show their messages the same way, at the field. The decision behind it: [ADR 0005](../../adr/0005-form-errors-are-problem-details.md).

## The invalid branch: problem details, shown at the field

| Boundary | Synchronous caller? | The invalid branch |
|---|---|---|
| HTTP, JSON API | yes, the client | answers `400` with the violations as [Problem details](../../../GLOSSARY.md#http-errors) ([HTTP JSON API with validation](../http-jsonapi/validation.md)) |
| HTTP, JSON view models | yes, the browser | the same `400` problem details; the browser shows each violation at its field |
| Kafka | no, nobody to reject a message to | records the message with its violations, then skips it ([Kafka with validation](../kafka/validation.md)) |

The user is waiting, so the request is rejected, with `400`, never `422`. The body is the JSON API's: `application/problem+json`, type `INVALID_INPUT`, one entry per violation with its `detail`, its `pointer` and its [Message code](../../../GLOSSARY.md#messages) with parameters, built by the module's problem details builder, never in a Receiver ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)). A form is flat, so each pointer names one field: `#/persons`.

```json
{"type": "https://example.org/problems/invalid-input", "title": "Invalid input", "status": 400,
 "errors": [{"detail": "must not be blank", "pointer": "#/name",
             "code": "jakarta.validation.constraints.NotBlank.message", "params": {}},
            {"detail": "must be greater than 0", "pointer": "#/persons",
             "code": "jakarta.validation.constraints.Positive.message", "params": {}}]}
```

**The text the user reads is added on the way to the form**, as the member `text` next to the code: by the `hono` extension in the browser with [htmx + Hono](../../techniques/htmx-hono/README.md), by the Front server as it passes the problem details through with [Hono in front](../../techniques/hono-in-front/README.md). The system's server sends codes and English only ([ADR 0010](../../adr/0010-message-codes-translated-where-templates-run.md), [Message codes](../../techniques/validation/README.md#message-codes)).

The browser never swaps it. The [Form problems extension](../../../GLOSSARY.md#validation) sets each message on the field named by its pointer through the Constraint Validation API, and the browser shows it like one of its own messages ([In the browser](#in-the-browser)). The form is not re-rendered, so the entered values stay as typed, and the form's View model needs neither an `errors` map nor the submitted values.

**Form input is text.** An Action takes its fields as `@FormParam String` and calls the domain's text overload, `parse(String, String)`. An `int` form parameter would make the framework answer a bare `400` before the method runs, for `"abc"` and for an empty field, and nobody would see a message at the field. As text, `"abc"` reaches `parse()` and becomes "must be a number" for that field, and a blank one "must not be blank". A missing field arrives as `null`, and `@NotBlank` reports it. A browser with `type="number"` sends no `"abc"`, but a caller with curl may.

**A Business rule** answers `409` problem details with its own [Problem type](../../../GLOSSARY.md#http-errors), as on the JSON API. It names no field: its Problem type is its Message code, and the extension shows its `text`, or its `detail` if it has none, for the whole form.

**Log** `<OP>_FORM_RECEIVED` with the raw values before any check; the problem details builder logs `<OP>_FORM_INVALID` (WARN) in the invalid branch. The Handler logs `<OP>_PROCESSING`.

## In the browser

Three pieces, all rules of the [validation Technique](../../techniques/validation/README.md#in-the-browser):

- **[Field constraints](../../../GLOSSARY.md#validation) in the form's View model.** The server derives them from the domain record when it builds the View model, and the template writes them as HTML attributes. The browser then blocks a blank name or `0` persons before any request.
- **A message for each validity state, in the same View model.** The browser shows the server's words for a constraint, not its own.
- **The Form problems extension.** When the server rejects the form anyway (a rule the browser cannot check, a browser without the check, an old page), it puts the server's messages where the browser puts its own.

```mermaid
sequenceDiagram
    participant U as user
    participant F as form (browser)
    participant X as form-problems extension
    participant A as Action
    U->>F: submit
    alt a Field constraint fails
        X->>F: setCustomValidity(the state's rendered text)
        F-->>U: native message at the field, no request
    else the browser's checks pass
        F->>A: POST name, persons
        alt valid
            A-->>F: 204, HX-Trigger
        else invalid
            A-->>X: 400 problem details, pointer #/persons
            X->>F: persons.setCustomValidity(text or detail), reportValidity()
            F-->>U: native message at the field
            U->>F: types in persons
            X->>F: persons.setCustomValidity(""), or the text of the state it is in now
        end
    end
```

The form's View model:

```json
{"route": "ReservationForm",
 "vm": {"constraints": {"name": {"required": "", "maxlength": "100"},
                        "persons": {"type": "number", "inputmode": "numeric", "step": "1", "required": "", "min": "1"}},
        "messages": {"name": {"valueMissing": {"code": "jakarta.validation.constraints.NotBlank.message", "params": {}}},
                     "persons": {"rangeUnderflow": {"code": "jakarta.validation.constraints.Positive.message", "params": {}}}}}}
```

`messages` holds, per field, a Message code and parameters for each **validity state** of the Constraint Validation API the field can be in (`valueMissing`, `rangeUnderflow`, …; shortened here). The attribute is not enough to choose the text: `min="1"` may come from `@Positive` ("must be greater than 0", as here) or from `@Min(1)` ("must be greater than or equal to 1", with `"params": {"value": 1}`). The View model holds no text and needs no locale, so it stays cached once per record.

The template writes no `type`, `required`, `min` or `maxlength` of its own; it spreads the field's constraints:

```html
<form hx-post="${reservationApi.accept()}" hx-swap="none">
  <input class="input" name="name" ${attrs(vm.constraints.name, vm.messages.name)}>
  <input class="input" name="persons" ${attrs(vm.constraints.persons, vm.messages.persons)}>
  <p class="help is-danger" data-form-problems></p>
  <button class="button is-primary">Reserve</button>
</form>
```

`attrs` also writes the translated text of each of the field's validity states, one attribute per state, where the extension reads it. In German:

```html
<input class="input" name="name" required="" maxlength="100" data-validity-value-missing="darf nicht leer sein">
```

A code the catalog has no message for writes no attribute, and the browser shows its own text.

`attrs` escapes each value and is the only place that writes attributes from data. The submit button is never disabled: the browser's check on submit shows the user which field to fix, and a disabled button shows nothing. `hx-swap="none"` because nothing an Action answers is swapped: success re-fetches the form's wrapper on the UI event, empty again.

### The extension

An htmx 4 extension, `form-problems`, registered with `htmx.defineExtension`, in the bundle beside the renderer ([htmx + Hono: The extension](../../techniques/htmx-hono/README.md#the-extension)) but independent of it: it works the same with server-rendered HTML. **It only shows text and has no catalog**, so it is the same in both UIs.

When the browser finds an invalid field (its `invalid` event, which does not bubble, so the extension listens in the capture phase), the extension takes the first validity state the field is in that has a `data-validity-*` attribute and sets its text with `setCustomValidity`, so the browser's message is the server's, word for word. The next edit clears it, or, if the field is still invalid, sets the text of the state it is in then. Waiting for the next `invalid` event is not enough: Firefox keeps its message open while the field stays invalid and reads the text again after each edit, so it would show its own ([svene/2026-11-29_tta-scaffolder#140](https://github.com/svene/2026-11-29_tta-scaffolder/issues/140), since 2.4.2). A field that still shows the server's message keeps it.

In `htmx_after_request`:

- it acts only when the request came from a form and the answer is `application/problem+json`;
- type `INVALID_INPUT`: for each error, pointer `#/x` → the form's `[name="x"]`: `setCustomValidity` with the error's `text`, or its `detail` if it has none (a code the catalog does not know), and an `input` listener that clears it once, as above; then `reportValidity()` on the first such field. The listener is attached so that a second answer does not stack listeners;
- an error whose pointer is `#`, nested (`#/items/1/quantity`), or names no field of the form, and a problem of another type: the text goes into the form's `[data-form-problems]` element if it has one, else into `#error-banner`. The text is the problem's `text`, or else its `detail`, for the application's own Problem types; for `about:blank` it is a generic text with the status ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md));
- it clears `[data-form-problems]` when the form is sent again.

A field keeps its server message until the user types in it, so the browser blocks the next submit of the same value. That is right: `parse()` is pure, so the same value fails the same way.

Verified in the Scaffolder prototype for [#5](https://github.com/svene/2026-12-06_tta/issues/5), before Message codes (htmx 4.0.2, Chromium only; Firefox and WebKit not tested):

- an invalid submit sends no request, by a click or by Enter in a field. The browser blocks it before the `submit` event, and htmx 4 checks too: for a form without `novalidate` it calls `form.reportValidity()` before collecting the form data and gives up if that fails;
- a server-reported field shows its `detail` as the native message, gets the focus and matches `:user-invalid`, also when the user never touched it (the submit attempt sets user validity); the other fields do not match; the typed value stays;
- typing clears the message, and the next submit reaches the server.

The Hono renderer still never swaps a problem details response; for a request from a form it leaves the message to this extension and shows no banner of its own ([htmx + Hono: The extension](../../techniques/htmx-hono/README.md#the-extension)).

## With Quarkus

```java
@POST
@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
public Response accept(@FormParam("name") String name, @FormParam("persons") String persons) {
    LOG.infof("RESERVATION_FORM_RECEIVED name=%s persons=%s", name, persons);
    return switch (Reservation.parse(name, persons)) {
        case Reservation reservation -> {
            reservationHandler.accept(reservation);
            yield Response.noContent()
                .header(HtmxHeaders.HX_TRIGGER, UiEventName.ReservationAccepted.name())
                .build();
        }
        case ParsedReservation.Invalid invalid ->
            ProblemResponse.invalidInput(LOG, "RESERVATION_FORM_INVALID", FieldViolation.of(invalid.violations()));
    };
}
```

The form's View model carries the Field constraints and, from the same constraints, the validity states' messages, both built once per record:

```java
public record ReservationFormVM(Map<String, Map<String, String>> constraints,
                                Map<String, Map<String, MessageCode>> messages) {
    private static final ReservationFormVM EMPTY = new ReservationFormVM(
        FieldConstraints.of(Reservation.class), FieldConstraints.messages(Reservation.class));
    public static ReservationFormVM empty() { return EMPTY; }
}
```

- **`FieldConstraints.of(Class<? extends Record>)`**, in `cross.htmlrender.infra`, reads the constraints of the record's canonical constructor through the Bean Validation metadata API (`ConstructorValidation.describe(…)`), the constructor the shared validation checks ([Validation with Quarkus](../../techniques/validation/quarkus.md)). It maps them per component, by the component's name:

  | Constraint or component type | Attributes |
  |---|---|
  | an integral type (`int`, `long`, `Integer`, `Long`) | `type="number"`, `inputmode="numeric"`, `step="1"` |
  | `LocalDate` | `type="date"` |
  | `@NotNull`, `@NotBlank`, `@NotEmpty` | `required` |
  | `@Min`, `@Max` | `min`, `max` |
  | `@Positive`, `@PositiveOrZero` on an integral type | `min="1"`, `min="0"` |
  | `@Size` | `minlength`, `maxlength` |
  | `@Email` | `type="email"` |
  | `@Pattern` | `pattern`, only if the regex means the same in Java and in the browser (see [In the browser](../../techniques/validation/README.md#in-the-browser)) |

  Any other constraint, a custom one included, is checked on the server only. The text form's constraints ("must be a number") add no attributes, because `type="number"` or `type="date"` covers them. They are read for `messages` only: the `@Pattern` gives the Message code of `badInput`, and for an integral type of `stepMismatch` too (`FieldConstraints.messages(…)`, since Scaffolder 1.13.0). If its message is written out in the annotation, it has no code and both states are missing.
- **The problem details builder** is the JSON API's `ProblemResponse.invalidInput`, with the same type URIs and the same pointers from `FieldViolation`. `ProblemDetail`, `ProblemType` and `ProblemResponse` come from the [Shared library](../../../GLOSSARY.md#structure) `tta-http` ([ADR 0011](../../adr/0011-domain-values-generated-from-a-shared-library.md)), which both inbound HTTP modules and the assembly module depend on ([Problem details with Quarkus](../http-jsonapi/README.md#quarkus)). A copy per module would let the type URIs drift apart; the view-model module depending on the JSON API module would tie two Technologies together. The module's own Business-rule problems are an enum in its `cross.problem` that implements `ProblemType` (the Scaffolder's `ActionProblem`).
- **An architecture rule** keeps it so: `json_vm_answers_errors_through_problem_response` ([Architecture tests](../../architecture/quarkus-maven.md#architecture-tests)).

Because the Field constraints come with each Envelope, a page always checks the rules of the server it talks to; there is no generated copy in the bundle to go stale ([Version skew](compared-with-server-html.md#version-skew)).

## Applying it to a new feature

1. Give the domain record its `parse()` and the text overload, as the [validation Technique](../../techniques/validation/) describes.
2. Give the form View model `constraints`, from `FieldConstraints.of(<Record>.class)`, and `messages`, from `FieldConstraints.messages(<Record>.class)`, built once. No `errors`, no entered values.
3. In the Action: take every field as `@FormParam String`, log `<OP>_FORM_RECEIVED`, `switch` exhaustively over `parse()`, call the Handler and answer `204` + `HX-Trigger` in the valid case, and answer `ProblemResponse.invalidInput(LOG, "<OP>_FORM_INVALID", …)` in the invalid case.
4. In the template: each field's `name` is the record component's name, its attributes are `${attrs(vm.constraints.<field>)}`, its validity states' texts are rendered with it, the form has `hx-swap="none"` and a `[data-form-problems]` element; no disabled submit button.

## Testing

In `<X>UiTest` (the Scaffolder's `ReservationUiTest`):

- invalid input gives `400`, `application/problem+json`, type `INVALID_INPUT`, and a pointer, a detail and a code per field (`#/name`, `#/persons`);
- one test per constraint, including a non-numeric and a blank number and a value above the limit;
- valid input gives `204` with its event, and a following `GET` of the list shows the new entry;
- the form's route answers the Field constraints and the validity states' codes its template needs;
- the receipt is logged with the raw input, also for invalid input.

`FieldConstraints` gets a plain unit test, one per row of its table, and one that an unknown constraint adds nothing.

One end-to-end spec ([e2e testing](../../techniques/e2e-testing/README.md)) covers the browser: an invalid value is blocked before any request is sent, and a violation only the server finds shows as the field's `validationMessage`. With a UI in several languages, it checks one of each in a language other than English. The extension's other branches are tested once, where it lives, not per feature.

## Trade-offs

- **The browser's messages, not the page's style.** A native message is a bubble at the field; it does not look like a Bulma `help is-danger` line. `:user-invalid` can be styled to mark the field. In return, a field shows the browser's and the server's messages the same way, and there is no form template with and without errors.
- **Flat forms.** A pointer names one field by `name`. A nested form would need a naming rule for its fields; until one exists, a nested violation shows as text for the whole form.
- **JavaScript decides where a message goes.** Without the extension a rejected form shows only the banner. The browser's own checks still work without it.

### How it got here

Before [ADR 0005](../../adr/0005-form-errors-are-problem-details.md) the invalid branch answered a `400` [Envelope](../../../GLOSSARY.md#ui), which the browser rendered like any Component route; htmx 4 swaps `4xx` responses by default, so it landed in the request's target. Two realisations existed:

- **The Scaffolder re-rendered the form with its errors.** The `400` named the form's own route (`{"route":"ReservationForm","vm":{"name":" ","persons":"abc","errors":{…}}}`), and one template served both cases. The form View model always carried `errors` (empty from `empty()`) and the submitted values unchanged, as text, a `null` as `""`, so `"abc"` came back as typed. `cross.htmlrender.infra.FormErrors.of(violations)` built the field-to-message map through `FieldViolation.of`, keeping the first message per field by sort order (a `LinkedHashMap` filled with `putIfAbsent`). The template keyed its lookup by `keyof ReservationFormVM`, and the form targeted its wrapper (`hx-target="closest div.box" hx-swap="outerHTML"`). A project without the validation Technique checked the form with [Hand-written validation](../../../GLOSSARY.md#validation), a `validate()` in the Action Receiver, with the same `400` Envelope.
- **The supermarket demo showed a fragment below the form.** Its admin page (`AdminReceiver`) has seven order forms, one per department (`POST /admin/order-fruits`, …), with two fields each. Invalid input answered `400` with the Envelope of a dedicated route, `OrderErrors`, whose View model is the messages (`OrderErrorsVM(List<String> messages)`, built with `UiResponse.response(BAD_REQUEST, UiRoute.OrderErrors, vm)`), into `<p class="help is-danger order-error">` below the form (`hx-target="next .order-error" hx-swap="innerHTML"`). Valid input answered `200` with an empty `text/html` body, not `204`, because htmx never swaps a `204` and the empty swap cleared a previous error. The same route answered the replenishment actions' `409` "request N is no longer pending". Receipt was logged through the audit log (`auditLogHandler.log("AdminReceiver: FRUITS_ORDER_RECEIVED", …)`), a Handler, so the audit log is still written only by Handlers. Its forms mirrored the order records' `@Min(1) @Max(2000)` by hand as `min`/`max` and kept the submit button disabled until the form was valid.

The re-render was the default, since every field got its message. It is gone because it was the one error of an HTTP Receiver that was not problem details, and because the browser's own checks showed elsewhere and differently from the server's.

## Sources

- The tta Scaffolder 1.13.0 ([PR #90](https://github.com/svene/2026-11-29_tta-scaffolder/pull/90)): `FieldConstraints.messages` and `ReservationFormVM`.
- The tta Scaffolder 1.11.0: `ActionProblem`, `FieldConstraints` and the problem details from `tta-http`.
- Yawar Amin, [Handling form errors in htmx](https://dev.to/yawaramin/handling-form-errors-in-htmx-3ncg), dev.to, October 2024: the server's violations set with `setCustomValidity` and reported with `reportValidity`, cleared when the field changes, listeners assigned so they do not stack, independent of htmx. It answers `422` with a `{field: message}` object; here it is `400` problem details, cleared on `input`.
- the validation skill @544d9fe, [references/boundaries/http-json-vm.md](https://github.com/svene/2026-11-17_ai-skills/blob/544d9fe/plugins/tta/skills/validation/references/boundaries/http-json-vm.md).
- the tta Scaffolder's [validation templates for inbound-http-json-vm](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/validation/inbound-http-json-vm) @60e0702 (`ReservationActionReceiver`, `FormErrors`), and `ReservationUiTest` in the htmx-hono templates.
- the supermarket demo @07dadee: `AdminReceiver` and `admin.ts` in [inbound-http-html](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/inbound-http-html), `AdminReceiverTest`; [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md), its admin-form paragraphs (they still describe the fragment as server-rendered HTML, `orderErrors.html`; the code at that commit answers the `OrderErrors` envelope).
