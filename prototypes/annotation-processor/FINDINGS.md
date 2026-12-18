# PROTOTYPE: an annotation processor for ParsedXxx and parse() (tta#59)

Throwaway, never merged. It answers [Code generation: an annotation processor for ParsedXxx and parse()](https://github.com/svene/2026-12-06_tta/issues/59) on the map [Validation, next steps](https://github.com/svene/2026-12-06_tta/issues/55).

## Setup

- `shop/`: `tta 1.8.0` with `--validation` only (no Kafka, no htmx + Hono, no OpenAPI, no Playwright), committed as generated, then the prototype on top. `annotation-processor.patch` is the prototype alone.
- A new module `validation-processor` (no dependencies) holds `DomainValueProcessor`. Two source-retention annotations sit in core's `cross.validation`: `@DomainValue` on the record and `@TextForm` on the text overload's private constructor. The processor needs them only by name.
- For a `@DomainValue` record `Xxx` it generates, in the record's package:
  - `ParsedXxx`: the sealed interface with `Invalid` and both `parse(...)` methods as statics, as the ticket asks;
  - `XxxConstraints`: package-private, with the two constructor constants and `validate`, `validateText`, `requireValid`.
- `Reservation` uses the processor. `Order` stays as generated, for comparison.
- Run it with `cd shop && ./mvnw verify`, which is green.

## What it removes, per Domain value

- The hand-written `ParsedXxx` file (15 lines).
- From the record: both `parse(...)` methods, the private `validate(...)`, the constants `CANONICAL_CONSTRUCTOR` and `TEXT_CONSTRUCTOR`, and the compact constructor's 4-line throw (now `ReservationConstraints.requireValid(name, persons);`).
- `Reservation` goes from 64 lines to 33, and `ParsedReservation.java` is gone, so 79 hand-written lines become 33. With the processor (241 lines in the prototype), the two annotations (30) and the Maven setup (about 30), a project needs about seven Domain values before it saves lines.
- The processor declares what the helper of [tta#58](https://github.com/svene/2026-12-06_tta/issues/58) only assumed: `@TextForm` names the text constructor, and the processor checks it at compile time (one `String` per component, the same names, a known text conversion per type). A mistake is a compile error on the right line, for example `Broken.java:[10,41] @TextForm parameter 1 is 'amount', the component is 'count'`.
- The generated code stays typed: `validate(String name, int persons)`, no `Object...`.

## What stays

- The record, its components with their constraints, and the compact constructor (one line now). A processor cannot change a class it reads.
- The `@TextForm` constructor with its `@Pattern`. Its constraints differ from the components', and only the record can declare a constructor of its own.
- `ConstructorValidation` and `FieldViolation`, unchanged. The generated code calls `declaredConstructor` and `validateParameters`, as the hand-written code did.
- The text conversions, now in a table in the processor: `String`, `int` and `long` only. A component of another type with a `@TextForm` is a compile error (`no text conversion for java.time.LocalDate`), until the processor learns it.

## What it costs

- **Call sites change.** Static methods of an interface are not inherited, so `Reservation.parse(...)` no longer exists. Every caller writes `ParsedReservation.parse(...)`: here `ReservationReceiver` and `ReservationTest`, and in general every receiver, test, the docs and the skill. Keeping `Reservation.parse` instead would mean hand-written one-line delegates in the record.
- **The rules change.** Two ArchUnit rules of `ValidationArchitectureTest` fail as generated: `domain_values_have_a_static_parse` (it looks for `parse` on the record) and `domain_values_validate_with_constructor_validation` (it looks for a call to `validateParameters` from the record). Both now also accept the generated places. `QuarkusConventionsTest.every_module_is_a_bean_archive` fails as well: it wants a `beans.xml` in every module, and the processor module is build-time only. So the Scaffolder's tests, its templates and the `tta:validation` skill would all change with it.
- **Maven setup.**
  - A module of its own, listed before `core`, with `<proc>none</proc>` so it does not process itself.
  - Since JDK 23 javac runs no processor it finds on the class path, so `core` names it in `annotationProcessorPaths`.
  - `annotationProcessorPaths` does not order the reactor, so `core` also needs a `provided`, `optional` dependency on the processor module.
  - `./mvnw -pl core compile` alone now fails (`Could not resolve dependencies … validation-processor`) until the processor is installed. `-am` works.
- **Quarkus dev mode does not run the processor** (`./mvnw quarkus:dev -pl app-server -am`). On a live reload it recompiles the changed record against the generated classes in `target/classes` from the last Maven build:
  - A wrong `@TextForm` (parameter `persons` renamed to `guests`) reloads without an error, and the API then reports `"pointer":"#/guests"` for the `persons` field. Maven `verify` rejects the same change.
  - A new component (`int tables`) reloads too, and the first request is a 500: `ExceptionInInitializerError` caused by `NoSuchMethodException: Reservation.<init>(java.lang.String,int)` in the stale `ReservationConstraints`. Before, the hand-written code lived in the record, so it was edited and recompiled together with it.
  - Restarting dev mode runs Maven and the processor, and that fixes both cases.
- **The processor's own traps.** `TypeMirror.toString()` includes type-use annotations, so a constrained component reads `@jakarta.validation.constraints.NotBlank java.lang.String`. The first build failed on that, and the processor now builds type names itself. Every processor error also brings a `cannot find symbol: class ParsedXxx` along with it, because the record refers to a type that was not generated. The processor is a small compiler plugin, written with string templates here (JavaPoet would be a dependency), that the project then owns and maintains.
- **Debugging.** The generated code is plain Java in `core/target/generated-sources/annotations`, so stack traces and breakpoints point there, for example `ReservationConstraints.<clinit>` in the dev-mode 500. The record's Javadoc links to the generated types, and those exist only after a build.
- **IDE: not tested.** IntelliJ was not opened. Open questions: does it run the processor from `annotationProcessorPaths` when that names a reactor module and not an installed jar, and does an edit regenerate on its own build or only on a Maven build? Until a build has run, `implements ParsedReservation` and every `ParsedReservation.parse` call show as errors.
- **Native image: not tested,** blocked by [svene/2026-11-29_tta-scaffolder#71](https://github.com/svene/2026-11-29_tta-scaffolder/issues/71) as in tta#58. The generated code does the same reflection as the hand-written code (`getDeclaredConstructor` in a static initializer), so the processor adds nothing to register.

## Addendum: dev mode runs the processor when app-server names it (tta#60)

The finding "Quarkus dev mode does not run the processor" above was a setup mistake. Quarkus 3.40.2's `DevMojo` reads `annotationProcessorPaths` and `annotationProcessors` only from the compiler-plugin configuration of the module that `quarkus:dev` runs on (`app-server`), then applies them to the compilation of every module, `core` included ([quarkus#10833](https://github.com/quarkusio/quarkus/issues/10833)). The prototype named the processor only in `core/pom.xml`.

Fix: `app-server/pom.xml` names the same `annotationProcessorPaths` (this commit). `quarkus:dev -X` logs `Found processor paths: [.../validation-processor/target/classes]`, so a reactor module resolves from its `target/classes`, and nothing needs installing.

Repeated in dev mode, with live reload:
- `@TextForm` parameter `persons` renamed to `guests`: the reload fails with the processor's compile error, `Reservation.java:30: error: @TextForm parameter 1 is 'guests', the component is 'persons'`, on Quarkus's error page. Reverting fixes it at once.
- A new component (`@Positive int tables`): `ParsedReservation` and `ReservationConstraints` regenerate with three parameters. The first request is a 500, `NoSuchMethodError: ParsedReservation.parse(String, String)` in `ReservationReceiver`: dev mode recompiles only changed files, so the receiver in another module still calls the old signature. The hand-written `Order` does the same with a new component (`NoSuchMethodError: Order.parse(String, String)`), so this is dev mode, not the processor. With the receiver updated, the request answers `400` with `#/tables` "must be greater than 0".

So dev mode is no longer a cost of the processor, provided the module that runs `quarkus:dev` names it.
