# PROTOTYPE: a helper for the canonical constructor (tta#58)

Throwaway, never merged. It answers [Code generation: a helper for the canonical constructor](https://github.com/svene/2026-12-06_tta/issues/58) on the map [Validation, next steps](https://github.com/svene/2026-12-06_tta/issues/55).

## Setup

- `shop/`: `tta 1.8.0` with `--validation` only (no Kafka, no htmx + Hono, no OpenAPI, no Playwright), then the prototype on top. `helper.patch` is the prototype alone.
- The helper goes into `ConstructorValidation` (`validate`, `validateText`, `requireValid`). It finds the canonical constructor from `getRecordComponents()`, and the text overload's constructor as "same arity, every parameter a `String`". Both are cached in a `ClassValue`.
- `Reservation` uses the helper. `Order` stays as generated, for comparison.
- `PrototypeHelperMisuseTest` (core) prints what a misuse looks like. It is not a real test.
- Run it with `cd shop && ./mvnw verify`, which is green.

## What it removes, per Domain value

- The two constants `CANONICAL_CONSTRUCTOR` and `TEXT_CONSTRUCTOR`, with their `declaredConstructor(X.class, String.class, int.class)` lists of parameter types.
- The private `validate(name, persons)`.
- The compact constructor's four-line throw, now `requireValid(Reservation.class, name, persons);`.
- The `java.lang.reflect.Constructor` import.

`Reservation` goes from 64 to 54 lines, and 10 of them are gone for good. `ConstructorValidation` gains about 45 lines, once per project. With two Domain values the project's line count about breaks even. With more, it saves about 10 lines each.

## What stays

- `parse(String, int)` and `parse(String, String)`: both bodies are unchanged except for the call.
- The text overload's private constructor with its `@Pattern`. The helper finds it but cannot write it, since its constraints differ from the components'.
- The sealed `ParsedXxx` with its `Invalid`.
- The `Integer.parseInt(x.trim())` in the text `parse` and in the private constructor.

So the bulk of the boilerplate named in the map stays. The helper removes only the constructor lookups.

## What it costs

- **Type safety.** The generated private `validate(String name, int persons)` had a typed signature. The helper takes `Object... args`, so swapped or missing arguments still compile. They fail at the first call, with clear Hibernate Validator messages:
  - swapped: `HV000163: The actual parameter type 'java.lang.Integer' is not assignable to the expected one 'class java.lang.String' for parameter 0 of 'R(String, int)'`
  - too few: `HV000181: Wrong number of parameters. … expects 2 parameters, but got 1.`
  - `null` for an `int` component: no violation (the constructor then throws a `NullPointerException` on unboxing). The old code had this too, through `validateParameters(Object...)`.
- **Error timing.** A missing text constructor fails lazily, at the first `validateText`: `IllegalStateException: NoSuchMethodException: …NoText.<init>(java.lang.String,java.lang.String)`. Before, a wrong parameter list failed eagerly, in the class's static initializer.
- **A convention instead of a declaration.** "The text constructor is the all-`String` one with the same arity" is implicit. A record whose components are all `String` has no separate text constructor, so the convention breaks there and needs a rule.
- **The ArchUnit rule.** `ValidationArchitectureTest.domain_values_validate_with_constructor_validation` names `validateParameters`. It had to accept `validate`, `validateText` and `requireValid` too, so the Scaffolder's test and the skill change along with the helper.
- **Reflection and startup.** It does the same reflection as before (`getDeclaredConstructor`), plus one `getRecordComponents()` per record. Both happen lazily on first use, once per class (`ClassValue`), where before they ran in static init. Nothing measurable.
- **Native image: not settled.** The native build (container build) succeeds, but every request that validates fails with `HV000064: Unable to instantiate ConstraintValidator: …NotBlankValidator` / `NoSuchMethodException: NotBlankValidator.<init>()`. The untouched `Order` fails the same way, so the cause is the generated validation itself, not the helper. Taking Quarkus's own `Validator` through CDI instead of `Validation.buildDefaultValidatorFactory()` did not fix it. Whether `getRecordComponents()` needs its own reflection registration can only be checked once that bug is fixed.
