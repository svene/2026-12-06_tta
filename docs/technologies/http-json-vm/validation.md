# HTTP JSON view models with validation

How the [validation Technique](../../techniques/validation/) applies at an [action](README.md#actions) of the browser UI. The Technique is the same everywhere: untrusted input becomes a domain value only through `parse()`, and the caller switches over the sealed result. The only thing that differs at each boundary is what the invalid branch does.

## The invalid branch: answer 400 with an envelope

| Boundary | Synchronous caller? | The invalid branch |
|---|---|---|
| HTTP, JSON API | yes, the client | answers `400` with the violations as [Problem details](../../../GLOSSARY.md#http-errors) ([HTTP JSON API with validation](../http-jsonapi/validation.md)) |
| HTTP, JSON view models | yes, the browser | answers `400` with an envelope that renders the errors |
| Kafka | no, nobody to reject a message to | records the message with its violations, then skips it ([Kafka with validation](../kafka/validation.md)) |

The user is waiting, so the request is rejected, with `400`, never `422`. Unlike the JSON API, the body is not problem details but an [Envelope](../../../GLOSSARY.md#ui): the browser renders it like any component route, with no error handling of its own. htmx 4 swaps `4xx` responses by default, so the envelope lands in the request's target. Every other error of the view models is problem details, which the browser never swaps ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)).

**Form input is text.** An action takes its fields as `@FormParam String` and calls the domain's text overload, `parse(String, String)`. An `int` form parameter would make the framework answer a bare `400` before the method runs, for `"abc"` and for an empty field, so the user would see no message. As text, `"abc"` reaches `parse()` and becomes "must be a number" for that field, and a blank one "must not be blank". A missing field arrives as `null`, and `@NotBlank` reports it.

**Log** `<OP>_FORM_RECEIVED` with the raw values before any check, and `<OP>_FORM_INVALID` (WARN) in the invalid branch. The Handler logs `<OP>_PROCESSING`.

Two realisations exist. They differ in what the envelope renders. (A scaffolder project without the validation Technique checks the form with a demo `validate()` in the action Receiver; the same `400` envelope, but the rules are not the domain's.)

### Scaffolder: the form again, with its errors

The `400` names the form's own route, so htmx re-renders the whole form into the same place. One template serves both cases:

- **The form VM always carries `errors`**: empty on `GET` (`ReservationFormVM.empty()`), one message per invalid field after a failed `POST`.
- **It holds the submitted values unchanged**, as text, so `"abc"` is shown back as typed and the user corrects it instead of retyping. A `null` value becomes `""`.

```json
{"route":"ReservationForm","vm":{"name":" ","persons":"abc","errors":{"name":"must not be blank","persons":"must be a number"}}}
```

```java
@POST
@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
@Produces(MediaType.APPLICATION_JSON)
public Response accept(@FormParam("name") String name, @FormParam("persons") String persons) {
    LOG.infof("RESERVATION_FORM_RECEIVED name=%s persons=%s", name, persons);
    return switch (Reservation.parse(name, persons)) {
        case Reservation reservation -> {
            reservationHandler.accept(reservation);
            yield Response.noContent()
                .header(HtmxHeaders.HX_TRIGGER, UiEventName.ReservationAccepted.name())
                .build();
        }
        case ParsedReservation.Invalid invalid -> {
            Map<String, String> errors = FormErrors.of(invalid.violations());
            LOG.warnf("RESERVATION_FORM_INVALID %s", errors);
            var form = new ReservationFormVM(name == null ? "" : name, persons == null ? "" : persons, errors);
            yield Response.status(Response.Status.BAD_REQUEST)
                .entity(new UiResponse(UiRouteName.ReservationForm, form))
                .build();
        }
    };
}
```

- **The mapping is shared.** `cross.htmlrender.infra.FormErrors.of(violations)` builds the field-to-message map for every action Receiver. It goes through `core`'s `cross.validation.FieldViolation.of`, so the field names are the same as on the JSON API and in the Kafka log. A field with several violations keeps the first by sort order (a `LinkedHashMap` filled with `putIfAbsent`), so the message is stable.
- **The template keys its error lookup by the VM's own field names** (`keyof ReservationFormVM`), so a renamed field breaks the type check.
- Valid input answers `204` with the event. Nothing is swapped; the list and the form's wrapper both listen for the event, so the list re-fetches and the form re-fetches empty. The `400` replaces the wrapper with the form rendered with its errors (`hx-target="closest div.box" hx-swap="outerHTML"`).

### Demo: an error fragment below the form

The supermarket demo's admin page (`AdminReceiver`) has seven order forms, one per department (`POST /admin/order-fruits`, `…/order-vegetables`, …), with only two fields each. It renders the errors as a small fragment below the form instead of re-rendering the form:

- **Invalid** answers `400` with the envelope of a dedicated route, `OrderErrors`, whose VM is the violations' messages: `OrderErrorsVM(List<String> messages)`, built with `UiResponse.response(BAD_REQUEST, UiRoute.OrderErrors, vm)`. The form targets the paragraph after it:

  ```html
  <form hx-post="…" hx-target="next .order-error" hx-swap="innerHTML">…</form>
  <p class="help is-danger order-error"></p>
  ```

- **Valid** answers `200` with an empty `text/html` body, not `204`. htmx never swaps a `204`, and the empty swap is what clears a previous error below the form.
- **Receipt** is logged through the audit log, `auditLogHandler.log("AdminReceiver: FRUITS_ORDER_RECEIVED", productName + " qty=" + quantity)`, with the raw input. The Receiver calls a Handler for it, so the audit log is still written only by Handlers.
- The same `OrderErrors` route answers the admin page's replenishment actions (fulfil, reject) with `409` "request N is no longer pending" when the request was handled meanwhile. That is a conflict, not a validation error, and it shows in the same place.

The browser also checks the forms (`min`/`max` mirror the order records' `@Min(1) @Max(2000)`, and the submit button stays disabled until the form is valid). That is user experience only: the server validates again.

### Choosing

| | Scaffolder | Demo |
|---|---|---|
| `400` envelope | the form's own route | a dedicated error route |
| errors | per field, next to the field | a list of messages below the form |
| entered values | sent back and shown | stay in the form, which is not swapped |
| success | `204` + `HX-Trigger` | `200`, empty body, which clears the error |

Take the form re-render as the default: every field gets its message, and the success path is the same `204` + event as every other action. The fragment suits a small form whose messages are clear without a field name.

## Applying it to a new feature

1. Give the domain record its `parse()` and the text overload, as the [validation Technique](../../techniques/validation/) describes.
2. Give the form VM the entered values as `String`, `Map<String, String> errors`, and `empty()`.
3. In the action: take every field as `@FormParam String`, log `<OP>_FORM_RECEIVED`, `switch` exhaustively over `parse()`, call the Handler and answer `204` + `HX-Trigger` in the valid case, and in the invalid case log `<OP>_FORM_INVALID` and answer `400` with the form's envelope, its values and `FormErrors.of(…)`.
4. In the template, show `errors[field]` next to each field.

## Testing

In `<X>UiTest` (the scaffolder's `ReservationUiTest`, the demo's `AdminReceiverTest`):

- invalid input gives `400`, the form's route, the submitted values unchanged (`vm.persons` is `"x"`), and a message per field (`vm.errors.name`, `vm.errors.persons`);
- one test per constraint, including a non-numeric and a blank number and a value above the limit;
- valid input gives `204` with its event (or the demo's `200` with an empty body), and a following `GET` of the list shows the new entry;
- the receipt is logged with the raw input, also for invalid input.

## Sources

- the validation skill @544d9fe, [references/boundaries/http-json-vm.md](https://github.com/svene/2026-11-17_ai-skills/blob/544d9fe/plugins/tta/skills/validation/references/boundaries/http-json-vm.md).
- the tta Scaffolder's [validation templates for inbound-http-json-vm](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/validation/inbound-http-json-vm) @60e0702 (`ReservationActionReceiver`, `FormErrors`), and `ReservationUiTest` in the htmx-hono templates.
- the supermarket demo @07dadee: `AdminReceiver` and `admin.ts` in [inbound-http-html](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/inbound-http-html), `AdminReceiverTest`; [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md), its admin-form paragraphs (they still describe the fragment as server-rendered HTML, `orderErrors.html`; the code at that commit answers the `OrderErrors` envelope).
