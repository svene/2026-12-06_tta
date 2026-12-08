# Validation with Quarkus

How the [validation Technique](README.md) is realised with Quarkus and Maven, with Bean Validation (Hibernate Validator) as the constraint library. A project the tta Scaffolder made with `validation=true` has all of this. Its reservation slice is the reference; the order slice (with Kafka) has the same shape.

## What a feature consists of

| Where | What | In the reservation slice |
|---|---|---|
| `core`, `cross.validation` | the shared plumbing: one validator, one violation mapper | `ConstructorValidation`, `FieldViolation` |
| `core`, feature slice | the domain value and its sealed result, two files | `Reservation`, `ParsedReservation` |
| `core`, tests | the domain value's unit test | `ReservationTest` |
| each inbound module | a Receiver that calls `parse()`; the module's shared shape for the invalid branch | see the [Technology pages](README.md#each-boundary-decides-the-invalid-branch) |
| assembly module, tests | the build-time rules | `ValidationArchitectureTest`, `ValidationConventionsTest` |

## The shared plumbing

`ConstructorValidation` checks arguments against the parameter constraints of a constructor, without calling it. One validator serves all domain values: building a `ValidatorFactory` is expensive, and a `Validator` is thread-safe.

```java
// core, cross.validation
public final class ConstructorValidation {
    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    /** A missing constructor is a programming error. */
    public static <T> Constructor<T> declaredConstructor(Class<T> type, Class<?>... parameterTypes) {
        try {
            return type.getDeclaredConstructor(parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    public static <T> Set<ConstraintViolation<T>> validateParameters(Constructor<T> constructor, Object... args) {
        return VALIDATOR.forExecutables().validateConstructorParameters(constructor, args);
    }
}
```

`FieldViolation` is the one mapper every boundary uses. Its path names the offending value from the input's root: the parameter's name (`persons` for `Reservation.persons`), and in a list the list's name and the item's index in front (`items`, `1`, `quantity`). The constructor node Bean Validation puts first is dropped. The field is the path's last node; forms and the Kafka log use it, the JSON API turns the whole path into a JSON Pointer. The order is by path, then message, so the output is stable.

```java
public record FieldViolation(List<String> path, String message) {
    private static final Comparator<FieldViolation> ORDER =
        Comparator.comparing((FieldViolation v) -> String.join("/", v.path()))
                  .thenComparing(FieldViolation::message);

    public static List<FieldViolation> of(Set<? extends ConstraintViolation<?>> violations) {
        return violations.stream().map(FieldViolation::of).sorted(ORDER).toList();
    }

    /** The violations of item {@code index} of the list {@code list}, e.g. items/1/quantity. */
    public static List<FieldViolation> ofItem(String list, int index, List<FieldViolation> violations) {
        return violations.stream()
            .map(v -> new FieldViolation(prefixed(List.of(list, String.valueOf(index)), v.path()), v.message()))
            .sorted(ORDER).toList();
    }

    public String field() {
        return path.isEmpty() ? "" : path.getLast();
    }

    private static FieldViolation of(ConstraintViolation<?> violation) {
        List<String> path = new ArrayList<>();
        for (Path.Node node : violation.getPropertyPath()) {
            if (node.getKind() == ElementKind.CONSTRUCTOR || node.getKind() == ElementKind.METHOD) continue;
            path.add(node.getName());
        }
        return new FieldViolation(List.copyOf(path), violation.getMessage());
    }

    private static List<String> prefixed(List<String> prefix, List<String> path) {
        return Stream.concat(prefix.stream(), path.stream()).toList();
    }
}
```

Before [ADR 0003](../../adr/0003-http-errors-are-problem-details.md) it was `FieldViolation(String field, String message)`, with only the last node; that was enough for a flat body but could not name an item in a list.

On top of it, each inbound module has its own shape: `ProblemDetail`, `ProblemType` and `ProblemResponse` in the JSON API ([HTTP JSON API: errors are problem details](../../technologies/http-jsonapi/README.md#errors-are-problem-details)), `FormErrors` in the JSON view models ([HTTP JSON view models with validation](../../technologies/http-json-vm/validation.md#scaffolder-the-form-again-with-its-errors)), and the log line in the Kafka Receiver ([Kafka with validation](../../technologies/kafka/validation.md)).

## The domain value

`ParsedReservation` is a file of its own, because a record cannot implement an interface nested inside itself (cyclic inheritance):

```java
public sealed interface ParsedReservation permits Reservation, ParsedReservation.Invalid {
    record Invalid(Set<ConstraintViolation<Reservation>> violations) implements ParsedReservation {}
}
```

The record carries the constraints on its components, and two constructors: the canonical one, which throws, and a private text one, which is never called.

```java
public record Reservation(@NotBlank String name, @Positive int persons) implements ParsedReservation {

    private static final Constructor<Reservation> CANONICAL_CONSTRUCTOR = declaredConstructor(Reservation.class, String.class, int.class);
    private static final Constructor<Reservation> TEXT_CONSTRUCTOR = declaredConstructor(Reservation.class, String.class, String.class);

    /** For trusted data only: throws IllegalArgumentException on a violation. */
    public Reservation {
        Set<ConstraintViolation<Reservation>> violations = validate(name, persons);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.iterator().next().getMessage());
        }
    }

    /**
     * Never invoked: it exists so that Bean Validation can check text input against its parameter constraints.
     * A record requires it to delegate to the canonical one. A blank persons passes @Pattern on purpose,
     * so it is reported only as "must not be blank".
     */
    private Reservation(@NotBlank String name,
                        @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String persons) {
        this(name, Integer.parseInt(persons.trim()));
    }

    /** Text input: checks that persons is a number (at most 9 digits, so it fits an int), then the same constraints. */
    public static ParsedReservation parse(String name, String persons) {
        Set<ConstraintViolation<Reservation>> violations = validateParameters(TEXT_CONSTRUCTOR, name, persons);
        return violations.isEmpty()
            ? parse(name, Integer.parseInt(persons.trim()))
            : new ParsedReservation.Invalid(violations);
    }

    public static ParsedReservation parse(String name, int persons) {
        Set<ConstraintViolation<Reservation>> violations = validate(name, persons);
        return violations.isEmpty()
            ? new Reservation(name, persons)
            : new ParsedReservation.Invalid(violations);
    }

    private static Set<ConstraintViolation<Reservation>> validate(String name, int persons) {
        return validateParameters(CANONICAL_CONSTRUCTOR, name, persons);
    }
}
```

- **`declaredConstructor(…)` names the parameter types.** Change the components and forget them, and the class fails when it is loaded, not silently.
- **The text overload is optional.** Leave out `TEXT_CONSTRUCTOR`, the private constructor and `parse(String, String)` where no input arrives as text.
- **Other components** work the same way, e.g. a nested domain value constrained `@NotNull`. A list is one domain value per item and one for the list, as in the demo's `PurchaseItem` and `Purchase` ([Lists](README.md#lists)).
- The demo's records use `@Min(1) @Max(2000)` on an order's quantity, `@Min(1) @Max(10_000)` on a delivery's. The Scaffolder's use `@Positive`.

## Build

- **The compiler keeps parameter names.** The root `pom.xml` sets `<parameters>true</parameters>` on `maven-compiler-plugin` (`-parameters`). Without it, the violations of `validateConstructorParameters` name `arg0` and `arg1` instead of the fields.
- **Declare what you use.** A module whose own classes use `jakarta.validation` declares `quarkus-hibernate-validator` in its `pom.xml`, with plain scope, not `test` (`ConstructorValidation` builds its validator at application runtime, not only in tests), and does not rely on getting it transitively. The convention is the project's, not only validation's: `core` has no Jackson dependency, and each adapter module that reads or writes JSON declares its own (`quarkus-rest-jackson`, `quarkus-rest-client-jackson` or `quarkus-jackson`). `core` always declares it; it is the Quarkus extension, not plain Hibernate Validator. The demo also declares it in `inbound-http-jsonapi` and `inbound-http-html`. In the Scaffolder's projects the inbound modules use only `FieldViolation` from core, so `core` is the only one.

## Enforcement

Two tests in the assembly module carry the build-enforced rows of [Enforcement](README.md#enforcement).

### `ValidationArchitectureTest`

ArchUnit, set up like the project's `ArchitectureTest`: the project's own JARs are imported, third-party JARs are excluded, tests are excluded, and ArchUnit does not resolve further types (`maxIterations…` set to `0`). Two predicates do the work:

- **An inbound class** is one whose class file came from a module path matching `/inbound-[^/]+/`. All modules share the feature and cross packages, so the package cannot tell.
- **A domain value** implements an interface whose simple name starts with `Parsed`, and is not nested in such an interface (that would be its `Invalid`).

| Test | Rule |
|---|---|
| `inbound_adapters_construct_domain_values_only_via_parse` | no inbound class calls a constructor of a domain value |
| `inbound_adapters_declare_no_constraints` | no inbound class depends on `jakarta.validation.constraints..`, `org.hibernate.validator.constraints..` or `@Valid` |
| `domain_values_have_a_static_parse` | every domain value has a `public static parse(…)` returning its `Parsed…` interface |
| `domain_values_validate_with_constructor_validation` | every domain value calls `ConstructorValidation.validateParameters` |
| `inbound_adapters_map_violations_through_the_shared_mappers` | no inbound class accesses `ConstraintViolation` or `jakarta.validation.Path…` |
| `json_api_answers_errors_through_problem_response` | in `inbound-http-jsonapi`, only `ProblemResponse` uses `Response.Status.BAD_REQUEST` or `CONFLICT`, constructs a `BadRequestException`, or names `application/problem+json`; a literal `status(400)` is not seen. Before ADR 0003 it was `json_api_answers_bad_requests_through_bad_request`, with `BadRequest` |
| `json_api_receivers_map_unreadable_bodies` | every class of `inbound-http-jsonapi` with a `@POST`, `@PUT` or `@PATCH` method that has a parameter without a JAX-RS annotation (the request body) declares a `@ServerExceptionMapper` method for `MismatchedInputException` and one for `WebApplicationException` ([HTTP JSON API with validation](../../technologies/http-jsonapi/validation.md#both-a-body-that-cannot-be-read)) |

Every rule's `.because(…)` points to the project README's validation link. The demo has only the first rule, inside its `ArchitectureTest`, with the same module predicate (and `.because("untrusted input must go through parse(), see validation.md")`); an earlier version selected classes by the name `…Receiver` and missed their helpers ([history 6](tutorial/06-enforcing-parse.md)). Its sibling rule `inbound_adapters_do_not_use_spis` uses the same predicate.

### `ValidationConventionsTest`

What the bytecode cannot show. It runs with the assembly module as the working directory, as Surefire and IDEs do, and reads files relative to its parent:

- `validation_architecture_test_is_not_disabled`: the file exists and contains no `@Disabled`;
- `core_brings_its_own_validator`: `core/pom.xml` declares `quarkus-hibernate-validator`;
- `validation_guide_stays_linked_from_the_architecture_section`: the README's `## Architecture` section links `…/validation.md)`.

## Testing

`ReservationTest` is plain JUnit 5 with AssertJ, without Quarkus:

| Case | Expects |
|---|---|
| `parse_returnsReservation_forValidInput` | `parse("guest", 3)` equals `new Reservation("guest", 3)` |
| `parse_returnsInvalid_forBlankName` (`""`, `" "`), `…_forNullName` | "must not be blank" |
| `parse_returnsInvalid_forPersonsNotPositive` (`0`, `-1`) | "must be greater than 0" |
| `parse_reportsEveryViolation` | both messages |
| `parseText_returnsReservation_forNumericPersons` (`"1"`, `" 42 "`, `"+7"`) | the value |
| `parseText_returnsInvalid_forNonNumericPersons` (`"abc"`, `"1.5"`, `"1 2"`, `"1234567890"`) | "must be a number" |
| `parseText_returnsInvalid_forMissingPersons` | "must not be blank" |
| `parseText_appliesTheIntConstraints_afterConversion` (`"0"`) | "must be greater than 0" |
| `parseText_reportsBlankNameAndNonNumericPersonsTogether` | both messages |
| `violations_nameTheField` | the path is `Reservation.persons` |
| `constructor_throws_forTrustedDataThatIsInvalid` | `IllegalArgumentException` |

The boundary tests (`ReservationReceiverTest`, `ReservationUiTest`, `OrderMessageReceiverTest`) are on the Technology pages. The demo's equivalents are `FruitOrderTest`, `FruitDeliveryTest` and `StockRequestTest` in core, and `ProductApiReceiverTest`, `AdminReceiverTest`, `KafkaMalformedMessageTest` and `KafkaTransientFailureTest` in `app-server`.

## Sources

- the tta Scaffolder's [validation templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/validation) @60e0702: `ConstructorValidation`, `FieldViolation`, `Reservation`, `ParsedReservation`, `Order`, `ParsedOrder`, `ReservationTest`, `OrderTest`, `ValidationArchitectureTest`, `ValidationConventionsTest`.
- the supermarket demo @07dadee: [validation-new-feature](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/tree/07dadee/docs/tutorial/validation-new-feature), sections 1, 4 and 5; [validation.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/docs/architecture/validation.md), "Where `quarkus-hibernate-validator` is declared" and its Part 2 reason; the root `pom.xml`; `ArchitectureTest`.
- [Quarkus: Validation with Hibernate Validator](https://quarkus.io/guides/validation); [quarkusio/quarkus discussion #32275](https://github.com/quarkusio/quarkus/discussions/32275), Hibernate Validator and reactive messaging (why `@Valid` is not used on a consumer).
