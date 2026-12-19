# Validation: parse, don't validate

A Technique for checking untrusted input in a TTA project. This page is the concept and how to apply it. The [tutorial](tutorial/README.md) takes a developer from no validation to this Technique in 17 steps, and says why each alternative was dropped. [Validation for a new feature](new-feature.md) applies it to one new feature, step by step. The realisation with Quarkus and Maven is in [Validation with Quarkus](quarkus.md).

## What it is

A domain value exists only if its constraints hold. Untrusted input becomes a domain value through one function, `parse()`. It returns a sealed result: the [Domain value](../../../GLOSSARY.md#validation) itself, or `Invalid` with every violation. The caller switches over that result, exhaustively. The rule in one sentence:

> Untrusted input reaches the core only as a domain value made by `parse()`; the Receiver decides what the invalid branch does.

"Parse, don't validate" means that the check is not a separate call that may be forgotten. It produces the type, so the compiler proves that every Handler gets checked data. A Handler or SPI that takes a `FlowerOrder` cannot receive an unchecked one.

```mermaid
flowchart LR
    W["wire input<br/>(request, message, form)"] --> P["parse()"]
    P -->|"domain value"| H[Handler]
    P -->|"Invalid(violations)"| B["invalid branch<br/>(per boundary)"]
    H -->|"sealed outcome"| R[Receiver answers]
```

## Where it sits in TTA

The checks form four **layers**. Each runs only if the one before passed, so a caller never gets a domain message for a field it did not send.

| Layer | Asks | Owned by | Example |
|---|---|---|---|
| Transport | can it be read at all? | the inbound Technology module | invalid JSON, a tombstone, a database that is down |
| Structure | is everything there, with the right type? | the [Wire type](../../../GLOSSARY.md#validation) (a request record, a schema); with a Text wire type, the text `parse()` | a missing field, `"abc"` for an integer |
| Domain | do the values satisfy the domain? | the domain value's `parse()`, in core | a blank name, a quantity of `-5` |
| Business | is it allowed now, given the state? | the Handler, in core | not enough stock |

The domain layer is where the two kinds of [validation](../../../GLOSSARY.md#validation) differ. [Hand-written validation](../../../GLOSSARY.md#validation) checks the [Domain constraints](../../../GLOSSARY.md#validation) with `if`s in each Receiver and hands on the same unchecked values; this Technique parses into a Domain value, with the same mechanism on every boundary. The other layers are the same in both kinds, and are named here so that each failure goes to the right layer:

- **Transport** failures are the Technology's business. On Kafka they are [Unprocessable messages](../../../GLOSSARY.md#messaging) or [Transient failures](../../../GLOSSARY.md#messaging) ([Kafka: Unprocessable and invalid messages](../../technologies/kafka/README.md#unprocessable-and-invalid-messages)). On HTTP an unreadable body (invalid JSON, an object where a single value belongs) is a `400` before the method runs, with the same [Problem details](../../../GLOSSARY.md#http-errors) as the other `400`s.
- **Structure** errors are the wire type's business. A [Typed wire type](../../../GLOSSARY.md#validation) finds them itself; a [Text wire type](../../../GLOSSARY.md#validation) hands them to the text `parse()`, which reports them with the domain violations ([Typed or text wire type](#typed-or-text-wire-type)). A schema handles them on Kafka with Avro ([With a schema](../../technologies/kafka/validation.md#with-a-schema-avro)).
- **Business rules** depend on state, so they are decided by the Handler after parsing ([Business rules are not validation](#business-rules-are-not-validation)).

In the [three panels](../../architecture/README.md#the-three-panels), the domain value and its `parse()` live in core, in the feature slice (`feature.<feature>`) or, when several features share it, in a cross slice (`cross.<concern>`). Inbound Technology modules call `parse()`; they declare no constraints of their own. The plumbing they share (one validator, one violation mapper) comes from a [Shared library](../../../GLOSSARY.md#structure) that core depends on.

| Recap | Kafka | HTTP JSON API | HTTP form (JSON view models) |
|---|---|---|---|
| Transport | invalid JSON, unknown schema id, tombstone → [Dead-letter topic](../../../GLOSSARY.md#messaging); database down → retry, then stop | invalid JSON, an object or array for a value → `400` | — |
| Structure | the schema | Typed wire type: `400`, structure errors; Text wire type: in the domain row | — (all fields are text) |
| Domain | log `<OP>_INVALID`, skip, next message | `400` problem details with the violations | the browser's checks first, from the same constraints; then `400` problem details, shown at the fields |
| Business | the Handler's outcome, e.g. a capped amount and a logged discrepancy | `409` | `409` problem details, shown for the whole form |

## Rules

### The domain value and `parse()`

- **The constraints sit on the domain value, once.** They are declarations on its components (not blank, at least 1, at most 2000), not hand-written `if`s. Every boundary (a JSON API, a form, a Kafka consumer) enforces the same ones, because they all call the same `parse()`.
- **`parse()` returns a sealed result: the value itself, or `Invalid`.** The result type is a sealed interface `ParsedXxx` with exactly two cases: the domain value `Xxx`, which implements it, and `ParsedXxx.Invalid`. There is no `Valid` wrapper: the domain value *is* the valid case, so a Handler takes `Xxx` directly.
- **The repetitive part is generated.** By hand you write what differs per domain value: the components with their constraints, and their text form. An annotation processor writes `ParsedXxx` and the logic of `parse()` from them, and the compiler reports a text form that does not match ([ADR 0011](../../adr/0011-domain-values-generated-from-a-shared-library.md)).
- **`Invalid` keeps every violation, with its path, message and invalid value.** `parse()` reports all violations at once, not the first. A list of strings would lose the path and the value.
- **`parse()` is pure.** It looks at the values only: no database, no clock, no other service. A check that needs state is a business rule.
- **The constructor throws on a violation, and is for [Trusted data](../../../GLOSSARY.md#validation) only.** Tests and core code that rebuild already-checked data (a row read back from the database) call it directly. Untrusted input never does: a throw at a boundary turns bad input into a `500`, or on Kafka into a stalled channel. A build-time rule enforces this ([Enforcement](#enforcement)).
- **The caller switches exhaustively, with no `default`.** A new case then breaks the build instead of falling through.
- **Upper limits are validation too.** A maximum quantity per order or per item is a domain constraint, not a business rule: it does not depend on state.

### Text input

A form field, or a field of a Text wire type, arrives as text. A number field that the framework converts itself rejects `"abc"` and an empty field before the code runs, so the user sees no message for the field. Instead, the domain value offers a **text overload**, `parse(String name, String quantity)`:

1. It checks the text against a second, text-typed set of constraints: not blank, and "must be a number" (an optional sign and at most 9 digits, so the value always fits an `int`).
2. If that passes, it converts and delegates to the typed `parse()`, so the same domain constraints apply.

A blank name and a non-numeric quantity are reported together. The text constraints are declared on a private, never-invoked constructor, so they sit next to the typed ones and are checked by the same mechanism. It takes one text per component, in the same order and with the same names; the compiler checks that. When a text check fails, only the text violations are reported, since there is no number to check the domain constraints against.

### Typed or text wire type

**Use a Text wire type.** Read every value field as text and let the [text overload](#text-input) of `parse()` check it. The contract stays typed, so a caller who follows it notices no difference. A caller who doesn't gets every error with its field name in one `400`, the Receiver has one layer instead of three, and there is less code. The Typed wire type is the alternative you will meet (the supermarket demo uses it); the reasons follow.

An API whose contract has typed fields, such as a JSON API that promises a number for `quantity`, can read its input in two ways. The **contract stays typed in both**: what differs is only the [Wire type](../../../GLOSSARY.md#validation) the Receiver reads into, which the caller never sees.

- A **[Typed wire type](../../../GLOSSARY.md#validation)** reads `quantity` as a number. The deserializer rejects a wrong type before parsing, and the wire type reports a missing field itself. Then the typed `parse()` runs.
- A **[Text wire type](../../../GLOSSARY.md#validation)** reads `quantity` as text and calls the [text overload](#text-input) of `parse()`. A missing field is "must not be blank", a wrong type is "must be a number", both in `Invalid`, together with the domain violations.

**A caller who follows the contract notices no difference.** It sends `5`, and both wire types accept it. The Text wire type is more defensive towards a caller who doesn't follow the contract, e.g. someone typing a request with curl: whatever text arrives, it becomes a violation with a field name, in the same `400` as every other violation.

| | Typed wire type | Text wire type |
|---|---|---|
| a caller that follows the contract | accepted | accepted |
| a missing field | a structure error from the wire type | "must not be blank" from the text `parse()` |
| a wrong type (`"abc"`, `true`, `5.7`) | a deserialization error, before any other check; `5.7` is silently truncated unless the reader is made strict | "must be a number", with the field name |
| several errors at once | a wrong type stops the request before the structure and domain checks | reported together, with the domain violations |
| `"5"` for a number | accepted, unless the reader is made strict | accepted |
| layers in the Receiver | deserialization, structure, domain | domain only |
| extra code | a strict reader, messages for deserialization errors, a structure check per wire type | the text overload on each domain value with a non-text component (needed for forms anyway) |
| a spec generated from the code | shows the contract's types | shows text unless each field states its contract type |

Both handle a body that cannot be read at all (invalid JSON, an object or array where a single value belongs) the same way: a `400` with the same problem details as any other invalid input, before the Receiver's method runs. Both accept `"5"` by default, so clients may come to rely on it either way.

The Typed wire type wins only one row: a spec generated from the code shows the contract's types without help. That doesn't outweigh the rest; with a Text wire type, each field states its contract type once (see [Trade-offs](#trade-offs)). The realisations: [HTTP JSON API: Below the domain](../../technologies/http-jsonapi/validation.md#below-the-domain-missing-and-mistyped-input).

### Lists

A list of items is parsed item by item, then as a whole:

- Each item is a domain value with its own `parse()` (`PurchaseItem`).
- The list is a domain value too (`Purchase(List<PurchaseItem>)`). Its `parse(List<ParsedPurchaseItem>)` takes the items' results.
- Its `Invalid` keeps the violations **by item index**, sorted, each with a path that starts with the list and the index (`items`, `1`, `quantity`). A boundary shows it in its own form: a JSON API as the pointer `#/items/1/quantity`, a log or a message as `items[1].quantity: must be greater than or equal to 1`.
- **All or nothing**: one invalid item makes the whole list invalid. An empty list is valid and does nothing.

Components need not be plain values: a domain value may hold another domain value, constrained as not null.

### Handlers and SPIs take domain values

A Handler's method takes the domain value (`order(FlowerOrder)`), never its parts (`order(String, int)`). The same holds for an SPI. Only the outbound Service unpacks the value, at its last step, into its own wire type. So the guarantee reaches from the Receiver to the outbound wire.

### Business rules are not validation

A [Business rule](../../../GLOSSARY.md#validation) depends on state, e.g. "only what is in stock can be sold". It cannot be in `parse()`, which is pure. The Handler decides it after parsing:

- **As a sealed outcome**, not an exception: `PurchaseOutcome = Completed | Rejected(List<Shortage>)`. The Receiver switches over it like over `parse()`.
- **Atomically**: the Handler checks and changes the state in one transaction, under a lock (in a fixed order, so two requests never deadlock). A check outside the lock races.
- **With its own answer**: `409` on HTTP, meaning "retry or ask for less", where `400` means "fix the request". On a JSON API it is problem details with the rule's own [Problem type](../../../GLOSSARY.md#http-errors) and its data as extension members (`shortages`), so a client switches on the type ([ADR 0003](../../adr/0003-http-errors-are-problem-details.md)). Where nobody waits (Kafka), the Handler applies its policy, e.g. it reserves what is available, and records the shortfall.

A Handler may also define the outcome so that it cannot fail, e.g. reserve the minimum of what was asked and what is available, and answer the capped amount.

### Each boundary decides the invalid branch

`parse()` is the same everywhere. What the `Invalid` branch does depends on one question: **is a caller waiting?**

| Boundary | Caller waiting? | The invalid branch | Page |
|---|---|---|---|
| HTTP, JSON API | yes, the client | `400` [Problem details](../../../GLOSSARY.md#http-errors) with the violations | [HTTP JSON API with validation](../../technologies/http-jsonapi/validation.md) |
| HTTP, JSON view models | yes, the browser | `400` problem details, shown at the form's fields ([ADR 0005](../../adr/0005-form-errors-are-problem-details.md)) | [HTTP JSON view models with validation](../../technologies/http-json-vm/validation.md) |
| Kafka | no | log `<OP>_INVALID` with the message and its violations, then skip it | [Kafka with validation](../../technologies/kafka/validation.md) |
| in-process events | — | none: the data is trusted | [below](#in-process-events) |

- The HTTP status is `400`, never `422`.
- An [Invalid message](../../../GLOSSARY.md#messaging) is a business rejection: it is skipped, never retried, and not sent to the Dead-letter topic, which is for [Unprocessable messages](../../../GLOSSARY.md#messaging). See [Unprocessable is not invalid](../../technologies/kafka/validation.md#unprocessable-is-not-invalid).
- Every boundary maps violations to `(path, message)` through **one shared mapper**, so the names and their order are the same on the JSON API, on a form and in the Kafka log. The path names the value from the input's root (`persons`; `items`, `1`, `quantity` in a list); the field is its last node; the order is by path, then message. A boundary adds its own shape on top (on HTTP, problem details with a JSON Pointer per violation; on Kafka, a log line), shared, never written in a Receiver.

#### In-process events

An event fired inside the application carries data that core built. It is trusted: the receiving side uses the domain value as is, or rebuilds it with the throwing constructor. The build-time rule for inbound modules does not apply. An event that relays outside input (a webhook passed on as an event) is untrusted: treat it at the boundary where the input arrived.

#### A new boundary

For a Technology without a page yet:

1. **Is the input untrusted?** If not, no parsing is needed.
2. **Keep the wire type bare** in the inbound Technology module, with no constraints; text stays text.
3. **Separate unprocessable from invalid**: input that cannot be read goes to the Technology's error path; input that can be read goes to `parse()`.
4. **Is a caller waiting?** Yes: reject, through the shared mapper and one shared error builder for the module (on HTTP, problem details). No: log and skip; or dead-letter it if it must be kept. Never retry an invalid input: it fails the same way again.
5. **Log** as below.
6. **Test** valid input, each violation, and unprocessable input.

### Message codes

A violation says what is wrong in two ways: as an English text, and as a [Message code](../../../GLOSSARY.md#messages) with its parameters. The text is for developers and logs, the code is for the user: it becomes text in the [User's language](../../../GLOSSARY.md#messages) **where the templates run**, through the [Message catalog](../../../GLOSSARY.md#messages). The system's server never translates ([ADR 0010](../../adr/0010-message-codes-translated-where-templates-run.md)). The catalogs, the choice of language and who adds the text are the [i18n Technique](../i18n/README.md); this is what validation adds to it:

> [!NOTE]
> The tta Scaffolder does not generate this yet. It is planned in [svene/2026-11-29_tta-scaffolder#76](https://github.com/svene/2026-11-29_tta-scaffolder/issues/76) (the codes) and [svene/2026-11-29_tta-scaffolder#87](https://github.com/svene/2026-11-29_tta-scaffolder/issues/87) (their text). Until then a user reads the browser's own messages and the server's `detail`.

- **Every violation in problem details carries a code and parameters**, as extension members (RFC 9457 allows them) next to `detail` and `pointer`. It is a rule of this Technique, so it holds on a JSON API too, whose clients may translate the codes themselves.
- **The code of a constraint is the validation library's own message key**, and its parameters are the constraint's attributes (`value: 2000` for a maximum). So the catalogs can be generated from the translations the library ships, with no table that maps names. A constraint whose message is written out in place has no key, and the user sees the English text: to translate it, give it a key.
- **The code of a [Business rule](../../../GLOSSARY.md#validation) is its [Problem type](../../../GLOSSARY.md#http-errors).**
- **Parameters are data**: numbers as numbers, dates as ISO texts, never formatted by the server.
- **A form's View model carries the codes of the browser's checks too**, one per validity state of a field ([In the browser](#in-the-browser)).
- **English stays** in `detail` (a JSON API's message, and the fallback for a code the catalog does not know), in `title`, and in every log line, Kafka's included.

### In the browser

A form is the one boundary where the constraints can also be checked before the input is sent. The browser does it, through the HTML constraint attributes (`required`, `min`, `maxlength`, …) and the **Constraint Validation API** behind them: it blocks the submit and shows its message at the field. The rules:

- **The browser's check is for the user only.** `parse()` on the server stays the only check that counts; a request that skips the browser (curl, an old page, a browser without the check) meets the same rules there. Rules across fields and [Business rules](../../../GLOSSARY.md#validation) are checked on the server only.
- **[Field constraints](../../../GLOSSARY.md#validation) are derived from the domain value, never written by hand.** When the server builds the form's View model, it reads the [Domain constraints](../../../GLOSSARY.md#validation) of the domain value's components and maps those the browser knows to attributes; the template writes them out. A rule changes in one place, and a page always gets the constraints of the server it talks to, with no generated copy to go stale.

  | Domain constraint | Attribute |
  |---|---|
  | an integer component | `type="number"`, `inputmode="numeric"`, `step="1"` |
  | not null, not blank, not empty | `required` |
  | a minimum, a maximum (also positive, positive or zero) | `min`, `max` |
  | a length | `minlength`, `maxlength` |
  | an e-mail address | `type="email"` |
  | a pattern | `pattern`, only if the regular expression means the same in the browser: an HTML `pattern` must match the whole value and is compiled with the `v` flag, so the server's dialect may differ in escapes, classes and flags |

  Every other constraint, a custom one included, is checked on the server only. The input stays text on the wire, so the text overload still runs.
- **The server's violations are shown where the browser shows its own.** An Action answers invalid input with the same `400` problem details as a JSON API. The [Form problems extension](../../../GLOSSARY.md#validation) sets each violation on the field its pointer names (`setCustomValidity`), reports it (`reportValidity`), and clears it when the user types in the field. A violation with no field of its own, and a Business rule's `409`, appear as text for the whole form. So a user sees one kind of message at a field, wherever it was found.
- **The browser's message for a constraint is the server's, word for word.** Left alone, the browser words its checks itself, in its own language. So beside the Field constraints the View model carries a [Message code](#message-codes) with parameters for each **validity state** a field can be in (`valueMissing`, `rangeUnderflow`, …). The attribute alone would not do: `min="1"` may come from "positive" or from "at least 1", which read differently. The template renders each state's text into the form field, and the extension shows that text when the browser finds the state. For a server's violation it shows the member `text`, added where the templates run, or `detail` if there is none. The extension itself has no catalog. The View model depends on no language, so it stays cached once per record.
- **The submit button stays enabled.** Submitting is how the browser shows the user which field to fix.

The realisation, with the extension in detail: [HTTP JSON view models with validation](../../technologies/http-json-vm/validation.md#in-the-browser). The decision: [ADR 0005](../../adr/0005-form-errors-are-problem-details.md).

### Logging

| Event | Level | When |
|---|---|---|
| `<OP>_RECEIVED` | INFO | first, in the Receiver, with the raw input, before any check |
| `<OP>_INVALID` | WARN | in the invalid branch, with the violations (Kafka adds topic, partition and offset) |
| `<OP>_PROCESSING` | INFO | in the Handler |

A form action uses `<OP>_FORM_RECEIVED` and `<OP>_FORM_INVALID`. HTTP logs `RECEIVED` only for requests that change state. A retry may log `RECEIVED` twice for one message.

### Enforcement

The rules that can be checked in the build are checked in the build. The architecture test recognises an inbound class by the module it was compiled in, not by its name or package, because all modules share the feature and cross packages.

| Check | Rule | Build-enforced |
|---|---|---|
| inbound adapters construct domain values only via `parse()` | any class of an inbound module, including a mapper a Receiver delegates to | yes |
| inbound adapters declare no constraints and no `@Valid` | the rules live on the domain value | yes |
| every domain value has a static `parse()` returning its `ParsedXxx` | | yes |
| every domain value is generated from its annotations | no hand-written checks, which would drift from the constraints on the components | yes |
| inbound adapters map violations only through the shared mappers | | yes |
| a JSON API answers errors only through its shared problem details builder | `400` and `409`; a rule of the architecture, so it holds without this Technique too | yes (sees the status constants, not a literal `400`) |
| an Action of the JSON view models answers errors only through the problem details builder, and no Envelope carries a `4xx` | the same rule for the view models' module ([ADR 0005](../../adr/0005-form-errors-are-problem-details.md)) | yes |
| a form's constraint attributes come from its Field constraints | no hand-written `required`, `min`, `maxlength` in a template | review |
| every JSON API Receiver declares the unreadable-body mappers | a body that cannot be read gets problem details too; a rule of the architecture, as the row above | yes |
| the validation architecture test is not disabled | fix the code, never switch the test off | yes |
| core declares its validator dependency itself | | yes |
| the project README links the validation guide | | yes |
| a Receiver passes fields to a Handler, or checks inline | | review |
| a rule in a Receiver or Handler instead of on the domain value | | review |
| a `switch` over `parse()` with a `default` | | review |
| missing `<OP>_RECEIVED` or `<OP>_INVALID` | | review |
| a Kafka Receiver retries or dead-letters an invalid message | | review |
| an HTTP status other than `400` for invalid input | | review |

A domain value is recognised by implementing an interface whose name starts with `Parsed`. A user class named `Parsed…` that is not this shape is renamed or converted, never exempted.

## Applying it to a new feature

[Validation for a new feature](new-feature.md) does this step by step. In short:

1. **In core**, write the domain value with its constraints, the throwing constructor and, where input is text, the text form. Add a `parse()` for each, one line that calls the generated code; the sealed `ParsedXxx` is generated. For a list, one domain value per item and one for the list.
2. **The Handler and the SPI take the domain value.** A check that needs state is a sealed outcome of the Handler.
3. **Each Receiver** logs `<OP>_RECEIVED`, calls `parse()` and switches over the result. The invalid branch is its boundary's: see the [Technology pages](#each-boundary-decides-the-invalid-branch).
4. **A new inbound module** declares the validator dependency itself.
5. **Tests**, as below.

### Converting an existing endpoint

A project that validates with annotations on its wire types (`@Valid`) converts one endpoint at a time, and each stage ends with a green build:

1. **Pick the candidates**: endpoints whose wire types carry constraints, with their files.
2. **Confirm** the list and the order with the people who own it.
3. **The domain value**: reuse the type the Handler already takes, if there is one. Move the wire type's constraints onto it, mark it for the processor and add `parse()`; add the text overload only where input is text.
4. **The Handler** takes the domain value.
5. **The Receiver** calls `parse()` and switches; the wire type becomes bare. An exception mapper for `ConstraintViolationException` that is now unused is removed.
6. **Tests**: a test that turns red after a rule moved is either test data that broke a rule it never noticed, or a rule that was moved wrongly. Report any change in behaviour (a status, a message) to the people who own the API.

## Testing

- **Per domain value**, a plain unit test, without a framework:
  - `parse()` of valid input returns the value;
  - one test per constraint returns `Invalid` naming the field, including `null` and the bounds;
  - several violations are all reported;
  - for the text overload: numbers with spaces and a sign pass; `"abc"`, `"1.5"`, `"1 2"` and a 10-digit number are "must be a number"; a missing value is "must not be blank"; the domain constraints apply after conversion; a blank name and a non-number are reported together;
  - the constructor throws for invalid trusted data.
- **Per boundary**, the tests on its Technology page: the invalid branch, and that an invalid input never reaches the Handler.
- **Per Handler with a business rule**: each outcome, and that a rejected request changed nothing.
- **The architecture test** needs nothing new for a new feature: it finds every `Parsed…` type by itself.
- **Field constraints**: the mapping from constraints to attributes has one unit test per row of its table, written once, not per feature. So has the mapping from constraints to validity states and their codes.
- **Message codes**: one test per HTTP module that a violation carries its code and parameters. That the user reads them in their language is the i18n Technique's one spec ([Testing](../i18n/README.md#testing)).
- **In the browser**, one end-to-end spec for the application, not per feature: an invalid value is blocked before any request is sent, and a violation only the server finds shows at its field ([e2e testing](../e2e-testing/README.md)).

## Trade-offs

- **One record, two jobs.** The domain value carries its constraints and its parsing. That ties it to the validation library's annotations, a dependency of core. In return the rules exist once.
- **A public, throwing constructor.** A record's canonical constructor must be as visible as the record, so the language cannot hide it. The rule "trusted data only" is a convention the build enforces for inbound modules only; core code is trusted to follow it.
- **Generated code.** Half of a domain value is written by a processor, from a library with its own releases. You find it in the build's output, not in the source tree, and every tool that compiles core has to run the processor; one that does not is reported when the class is loaded. In return about 79 hand-written lines per domain value become about 37, and the text form is checked by the compiler ([ADR 0011](../../adr/0011-domain-values-generated-from-a-shared-library.md)).
- **Two types per domain value.** The sealed interface cannot be nested in the record that implements it (the compiler rejects it as cyclic inheritance), so `ParsedXxx` is a type of its own. It is generated, so it costs no file.
- **No shared generic `Parsed<T>`.** A generic sealed type would let any code build its valid case, so `parse()` would no longer be the only way in: the language cannot give a public record a constructor more restrictive than the record. A per-type `Valid` wrapper with private constructors is sound (private access reaches the whole top-level type, so `parse()` can call them) but needs the same boilerplate for every type. The domain value as the valid case avoids both. The cost is a `ParsedXxx` per type, which the processor writes.
- **`Xxx implements ParsedXxx`.** The domain value knows the type of its own parse result, which a purist would object to: a domain type should not know how its parsing outcome is represented. It is the price of having no wrapper, accepted after the alternatives above.
- **The text overload** costs a second constructor that is never called; it keeps the text constraints declarative and next to the typed ones.
- **A Text wire type** differs from the contract it implements. The caller does not notice, but a spec generated from the code does: each field has to state its contract type ([Typed or text wire type](#typed-or-text-wire-type)). With a hand-written spec ([OpenAPI](../openapi/README.md)) the question does not arise: the spec states the contract's type, and the Wire type reads it as text.
- **Two checks of one rule in a form.** The browser checks the Field constraints, the server all constraints. They cannot drift, since both come from the domain value, and both take their text from one Message catalog.
- **Codes are published.** A client may switch on a [Message code](#message-codes), so it is as stable as a Problem type, and its name is the validation library's: changing the library changes the codes.
- **Native messages.** The browser's message bubble does not follow the page's style and differs between browsers; a page can style the invalid field (`:user-invalid`) but not the bubble. In return there is one way to show a field's error, for both checks.
- **Not the framework's `@Valid`.** `@Valid` on a wire type is fine where there is no domain type. With one, it is a second copy of the rules, which drifts: valid requests get a `400`, or the request passes and the domain constructor throws, a `500`. It also does not apply to message consumers.

### Rejected alternatives

| Ref | Alternative | Why not | See |
|---|---|---|---|
| RCHECK-IN-HANDLER | a check in each Handler | forgotten in one; the type does not prove it ran | [tutorial 1](tutorial/01-no-validation.md) |
| RTHROW-AT-BOUNDARY | a throwing constructor at the boundary | `500` on HTTP; a stalled channel on Kafka | [tutorial 2](tutorial/02-throwing-constructor.md) |
| RHIDDEN-IMPL | an interface with a hidden implementation class | the deserializer needs to be told the class; twice the types | [tutorial 3](tutorial/03-optional-parse.md) |
| ROPTIONAL-PARSE | `parse()` returning an optional | loses the reason | [tutorial 3](tutorial/03-optional-parse.md) |
| RVALID-WRAPPER | a `Valid` wrapper, or a shared `Parsed<T>` | cannot stop `new Valid(…)`; or boilerplate for every type | [tutorial 4](tutorial/04-sealed-parse-result.md) |
| RNESTED-PARSED | `ParsedXxx` nested in the record | cyclic inheritance | [tutorial 4](tutorial/04-sealed-parse-result.md) |
| RBY-PROPERTY-NAME | validating each value by property name | names as strings drift from the record | [tutorial 5](tutorial/05-bean-validation.md) |
| RVALID-ON-CONSUMER | the framework's `@Valid` on a message consumer | not supported, and not built for it | [tutorial 5](tutorial/05-bean-validation.md) |
| RDEPRECATED-CONSTRUCTOR | deprecating the constructor | a warning does not fail the build | [tutorial 6](tutorial/06-enforcing-parse.md) |
| RDLT-ALONE | a dead-letter topic alone | retries a transient failure into the topic | [tutorial 8](tutorial/08-transient-failures.md) |
| RVALID-ON-WIRE-TYPE | `@Valid` on the wire type | a second copy of the rules | [tutorial 9](tutorial/09-http-declarative-valid.md) |
| RDESERIALIZE-INTO-DOMAIN | deserializing into the domain type | a violation becomes a `500` | [tutorial 10](tutorial/10-http-same-parse.md) |
| RINVALID-AS-STRINGS | `Invalid(List<String>)`, or a third case `Unparseable` | loses path and value; every `switch` must handle a third case | [tutorial 12](tutorial/12-html-form-text.md) |
| RSTOCK-AS-VIOLATION | missing stock as a violation | depends on state, so `parse()` would not be pure | [tutorial 14](tutorial/14-business-rules.md) |
| RSCHEMA-CONSTRAINTS | constraints in the message schema | a second copy, in another language | [tutorial 15](tutorial/15-avro-schema.md) |
| ROUTAGE-IN-DLT-STRATEGY | deciding an outage in the dead-letter strategy | it sees only the message of the original exception, so it would match strings | [tutorial 16](tutorial/16-registry-outage.md) |

## Sources

- the supermarket demo @07dadee:
  - [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md), Part 1 and Part 2;
  - [validation-history](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/docs/tutorial/validation-history), steps 1–17;
  - [validation-new-feature](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/docs/tutorial/validation-new-feature);
  - `ArchitectureTest`, `inbound_adapters_construct_domain_values_only_via_parse`.
- the validation skill @544d9fe: [SKILL.md](https://github.com/svene/2026-11-17_ai-skills/blob/544d9fe/plugins/tta/skills/validation/SKILL.md) and its [references](https://github.com/svene/2026-11-17_ai-skills/tree/544d9fe/plugins/tta/skills/validation/references) (`existing-project.md`, `in-process-events.md`, `new-boundary.md`, `conformance-check.md`).
- [svene/2026-12-18_tta-libs](https://github.com/svene/2026-12-18_tta-libs) 0.1.0: the processor and the plumbing.
- the tta Scaffolder's [validation templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/validation) @60e0702.
- Yawar Amin, [Handling form errors in htmx](https://dev.to/yawaramin/handling-form-errors-in-htmx-3ncg), dev.to, October 2024: the server's violations shown through the Constraint Validation API.
- MDN, [Client-side form validation](https://developer.mozilla.org/en-US/docs/Learn_web_development/Extensions/Forms/Form_validation) and the [`pattern` attribute](https://developer.mozilla.org/en-US/docs/Web/HTML/Reference/Attributes/pattern): client-side checks are for the user, never a substitute for the server's; `pattern` matches the whole value with the `v` flag.
