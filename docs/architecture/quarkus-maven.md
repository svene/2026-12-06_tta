# Reference realisation: Quarkus + Maven

How the [Triptych architecture](README.md) is realised in a Quarkus multi-module Maven project. The [tta Scaffolder](https://github.com/svene/2026-11-29_tta-scaffolder) generates this setup, and the [supermarket demo](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech) is a full example of it.

## Modules

Each [Module kind](../../GLOSSARY.md#structure) is a Maven module:

| Module | Maven | Notes |
|---|---|---|
| `core` | plain Java + CDI | No Quarkus extensions, no framework annotations beyond `@ApplicationScoped` and `@Inject`. Testable without a container. |
| `inbound-<technology>` | depends on `core` plus the Technology's Quarkus extensions | e.g. `inbound-kafka`, `inbound-http-jsonapi`, `inbound-http-html`, `inbound-event` |
| `lib-<technology>` | depends on `core` plus the Technology's Quarkus extensions | A [Library module](../../GLOSSARY.md#structure) ([ADR 0007](../adr/0007-library-modules.md)), for code of the project's own that several Technology modules share. Code that is the same in every project comes from a released [Shared library](../../GLOSSARY.md#structure) instead ([ADR 0011](../adr/0011-domain-values-generated-from-a-shared-library.md)): the [Problem details](../../GLOSSARY.md#http-errors) are in `tta-http`, on which every inbound HTTP module and the assembly module's global mappers depend. So the Scaffolder's projects have no Library module any more; until 1.11.0 they had one for the Problem details (`lib-http`, before 0.14.0 `inbound-http-problem`). Each HTTP module keeps the enum of its Business-rule problems in its `cross.problem`, and the mappers stay in the assembly module's own `cross.problem`. |
| `outbound-<technology>` | depends on `core` plus the Technology's Quarkus extensions | e.g. `outbound-postgres`, `outbound-kafka`, `outbound-httpclient`, `outbound-webservice` |
| `app-server` | the deployable Quarkus runner; depends on `core`, every Technology module and, for development and test, every External surrogate module | No main sources. Holds `application.properties`, the boot test, the adapters' `@QuarkusTest`s and the architecture tests. |
| `external-<direction>-<technology>` | depends on nothing in the system | Runs in the same Quarkus process in dev and test. |
| `e2e-<tool>` | not a Maven module of the reactor (e.g. a Node project for Playwright) | See [end-to-end testing](../techniques/e2e-testing/README.md). |

The supermarket demo's modules, as an example of how a real project fills the kinds:

| Module | Technology | Library |
|---|---|---|
| `inbound-http-html` | [HTTP with JSON view models](../technologies/http-json-vm/) (the module predates the name; a new project calls it `inbound-http-json-vm`) | JAX-RS; pages rendered in the browser with hono/html |
| `inbound-http-jsonapi` | HTTP with a JSON API | JAX-RS |
| `inbound-kafka` | Kafka | SmallRye Reactive Messaging |
| `inbound-event` | in-process async events fired by `core` | CDI `@ObservesAsync` |
| `outbound-postgres` | Postgres | plain SQL over JDBC (Agroal), Flyway |
| `outbound-mongodb` | MongoDB | MongoDB with Panache |
| `outbound-httpclient` | HTTP client calls to REST APIs | MicroProfile REST Client |
| `outbound-webservice` | SOAP | Apache CXF client |
| `outbound-kafka` | Kafka | SmallRye Reactive Messaging `Emitter` |
| `external-outbound-rest` / `-soap` / `-kafka` | surrogates of suppliers | JAX-RS / CXF server / Kafka, each echoing deliveries onto Kafka |
| `external-inbound-kafka` | surrogate of the store checkout systems | Quarkus Scheduler + Kafka producer |

External surrogates can share Kafka topics with the application in dev and test because Quarkus Dev Services starts one broker for all of them.

## Packages

Every module shares one package tree under the root package (in a scaffolded project, `package` in `.tta-scaffolder.properties`): `<root>.feature.<x>` and `<root>.cross.<y>`, and `<root>.external.<system>` for surrogates. Because one package spans several modules, Quarkus logs a *split package* warning at build time. It is expected; leave it.

## Bean discovery

Every module except `app-server` has `src/main/resources/META-INF/beans.xml`, so Quarkus discovers its CDI beans whether Maven or an IDE compiled the module. Do not use the `jandex-maven-plugin` instead: an index written by a Maven build goes stale after an IDE rebuild.

## Architecture tests

`app-server/src/test/java/<root>/devsupport/` holds the tests. A scaffolded project owns them from then on.

- **`TriptychArchitecture`**: an ArchUnit `ArchRule` in the style of `Architectures.onionArchitecture()`, used as `triptychArchitecture("org.acme.app").check(classes)`. It checks that:
  - `*SPI` classes are interfaces and public. These two rules allow an empty match, since a project without any outbound port is valid.
  - every `*SPI`, `*Handler`, `*Receiver` and `*Service` resides under `<root>.feature..` or `<root>.cross..`;
  - no two `<root>.feature.(*)` slices depend on each other. Cross classes never match the slice pattern, so they are exempt here;
  - no class in `<root>.cross..` depends on a class in `<root>.feature..`, without exception ([ADR 0008](../adr/0008-contracts-in-their-feature-slice.md));
  - the slices are free of cycles, feature and cross alike.

  ```java
  noClasses().that().resideInAPackage(crossBucketPackage())
      .should().dependOnClassesThat().resideInAPackage(featureBucketPackage()),
  slices().matching(config.rootPackage() + ".(*).(*)..").namingSlices("$1.$2").should().beFreeOfCycles()
  ```

  It sees classes only. The TypeScript beside them has a conventions test of its own ([htmx + Hono with Quarkus](../techniques/htmx-hono/quarkus.md#where-the-files-are)).

  No rule checks that a module's generated [Contracts](../../GLOSSARY.md#boundary) sit in the right feature slice: a missing or misnamed generator execution already fails the compile, because the Receiver cannot find its `<X>Contract`.

  The root package, the `feature` and `cross` segment names and the four suffixes come from `TriptychArchitectureConfig`, which defaults to the Triptych convention.
- **`ArchitectureTest`** runs `TriptychArchitecture`, and `inbound_adapters_do_not_use_spis`: no class of an `inbound-*` module may depend on a class whose name ends in `SPI`. The rule covers every class of the module, not just Receivers, so a helper a Receiver delegates to cannot slip through. With a JSON API module it also runs the JSON API's error rules ([HTTP JSON API: errors are problem details](../technologies/http-jsonapi/README.md#errors-are-problem-details)):
  - `json_api_answers_errors_through_problem_response`: in `inbound-http-jsonapi`, only `ProblemResponse` uses `Response.Status.BAD_REQUEST` or `CONFLICT`, constructs a `BadRequestException`, or names `application/problem+json`. A literal `status(400)` is not seen. A string constant is inlined at compile time, so the media type is found by scanning the class files' bytes, and a class that uses `ProblemResponse`'s constant for it is flagged too. Interfaces are exempt: a Contract generated by the [OpenAPI Technique](../techniques/openapi/README.md) names the media type in its `@Produces`. Before ADR 0003 it was `json_api_answers_bad_requests_through_bad_request`, with `BadRequest`, in `ValidationArchitectureTest`;
  - `json_api_receivers_map_unreadable_bodies`: every class of `inbound-http-jsonapi` with a `@POST`, `@PUT` or `@PATCH` method that has a parameter without a JAX-RS annotation (the request body) declares a `@ServerExceptionMapper` method for `MismatchedInputException` and one for `WebApplicationException`. The rule finds the JAX-RS annotations on the class and on its interfaces, since a Receiver that implements an OpenAPI Contract inherits them ([a body that cannot be read](../technologies/http-jsonapi/validation.md#both-a-body-that-cannot-be-read)).
  With a JSON view-model module it runs the same rule for it ([ADR 0005](../adr/0005-form-errors-are-problem-details.md)):
  - `json_vm_answers_errors_through_problem_response`: in `inbound-http-json-vm`, only the problem details builder uses `BAD_REQUEST` or `CONFLICT`, or names `application/problem+json`, as in the rule above; and `UiResponse` is never built with a status other than `200`, so no Envelope carries an error. Both rules name the one `ProblemResponse` of `tta-http`.
- **`ArchitectureTest`** also checks the [Library modules](../../GLOSSARY.md#structure) ([ADR 0007](../adr/0007-library-modules.md)). A class belongs to a module by the path of its class file, as for the `inbound-*` rule: `lib-*` is a library module, `inbound-*` and `outbound-*` are Technology modules.
  - `library_modules_hold_only_cross_code`: every class of a library module is in a Cross slice, `<root>.cross..`;
  - `library_modules_hold_no_triptych_role`: no class of a library module is named `*SPI`, `*Handler`, `*Receiver` or `*Service`, or carries a class-level JAX-RS `@Path`, which would make it a Receiver;
  - `library_modules_use_no_technology_module_and_no_spi`: no class of a library module depends on a class of a Technology module or on an SPI. That a library module may depend only on `core` and its Technology's framework is not an ArchUnit rule: the Maven dependencies enforce it. That it serves only one Technology is not checked.
- **`AvroArchitectureTest`**, with an Avro channel ([Code generated from an API description](README.md#code-generated-from-an-api-description)). A class generated from an Avro schema carries `@org.apache.avro.specific.AvroGenerated`; a class belongs to a module by the path of its class file, as above.
  - `avro_generated_classes_live_in_a_technology_module`: every generated class comes from an `inbound-*` or `outbound-*` module. This is the rule a schema put into `core` to share it breaks; the module graph already keeps a Technology module's class out of `core`.
  - `only_technology_modules_use_avro`: no class outside the Technology modules depends on `org.apache.avro..` or on a generated class.
  - `handlers_and_spis_never_see_a_generated_avro_class`: no `*Handler` or `*SPI` does either.
- **`archunit.properties`** sets `archRule.failOnEmptyShould=true`, so a scan that finds nothing fails.
- **`QuarkusConventionsTest`** checks Quarkus setup rather than architecture: every module the parent pom lists, except `app-server`, has its `beans.xml`. Further Quarkus checks go here, not into `ArchitectureTest`.

Two details make the scan see what it must:

- Every module reaches `app-server` as a JAR dependency. ArchUnit's predefined `DO_NOT_INCLUDE_JARS` would leave only `app-server`'s own classes and make every rule pass vacuously. Use a custom import option instead that skips only third-party JARs: keep a JAR if its path contains the project's package or groupId path.
- Packages cannot tell modules apart. The inbound predicate therefore matches the class file's location against `/inbound-[^/]+/`, which covers `…/inbound-x/target/classes/…`, `…/inbound-x/target/inbound-x-<v>.jar!/…` and the local repository's `…/inbound-x/<v>/inbound-x-<v>.jar!/…`.

Where External surrogates live in the same build, exclude `<root>.external` from the import entirely, rather than exempting it rule by rule. Setting ArchUnit's `import.dependencyResolutionProcess.maxIterationsFor*` properties to `0` keeps the scan fast, because only the project's classes matter.

Techniques add their own rules to `ArchitectureTest`; see [validation](../techniques/validation/) and [virtual threads](../techniques/virtual-threads/README.md).

## Tests

| Code | Test | Module |
|---|---|---|
| domain, Handlers | plain JUnit + AssertJ | `core` |
| Receivers and Services | `@QuarkusTest` against the booted app: RestAssured for HTTP, Dev Services for Kafka or a database | `app-server` |
| logic in an adapter module beyond translating a call | plain JUnit + AssertJ, no Quarkus boot; add `junit-jupiter` and `assertj-core` in test scope (the Quarkus BOM manages the versions) | that module |

Only `app-server` boots Quarkus, because only it has the SPI implementations and the configuration together. `@InjectMock` and `@InjectSpy` work on classes, so a Handler can be mocked without an interface. Flow tests wait for messages to travel through Kafka with Awaitility.

Run only what a change touches while working, and the full suite before committing. In the demo (2026-10):

| Scope | Command | Time |
|---|---|---|
| domain only | `mvn test -pl core` | ≈ 2 s |
| single test classes | `mvn test -pl app-server -am -Dtest='ShopReceiverTest,Cashpoint*' -Dsurefire.failIfNoSpecifiedTests=false` | ≈ 25 s |
| quick suite, without classes tagged `slow` | `mvn test -pl app-server -am -DexcludedGroups=slow` | ≈ 65 s |
| full suite | `mvn test -pl app-server -am` | ≈ 1:35 |

Tag a test class `slow` when it needs a Quarkus instance of its own (a test profile). Quarkus orders the test classes so that those of one profile run together; set a secondary order with `quarkus.test.class-orderer` in the test's config, never with `junit.jupiter.testclass.order.default` in `junit-platform.properties`, which replaces Quarkus's orderer and fails the run once there is a test profile. `mvn -pl app-server quarkus:test` (continuous testing) reruns only the tests affected by each saved change.

## Adding a Technology module

1. **Pom.** Like `core/pom.xml`: the same parent, `<artifactId><direction>-<technology></artifactId>`, a dependency on `core` (`${project.groupId}`, version from dependency management) and the Technology's Quarkus extensions. Copy `core`'s `META-INF/beans.xml`.
2. **Wire it** in the parent pom, next to its siblings: a `<module>` entry before `app-server`, a dependency-management entry with `${project.groupId}` / `${project.version}`, and any version property. Add the module as a dependency of `app-server`.
3. **Adapter** under `<root>.feature.<x>` or `<root>.cross.<y>`.
   - Inbound: a `*Receiver` that injects the Handler. The Technology's own message and request types (its [Wire types](../../GLOSSARY.md#validation)) stay in the module, and the Receiver maps them to domain values before it calls the Handler.
   - Outbound: first the `*SPI` in `core` (reuse an existing one where it fits), then a `*Service` implementing it, then the Handler method that uses it.
4. **Config** in `app-server/src/main/resources/application.properties`. Where Dev Services provides the backing service, leave its URL unset and say so in a comment.
5. **Test**: a `@QuarkusTest` in `app-server` that drives the adapter through the Technology itself. Technologies backed by Dev Services need Docker (or Podman).
6. **Verify**: `./mvnw verify` is green, including `ArchitectureTest` and `QuarkusConventionsTest`.

## Adding a feature

A feature `<x>` gets the package `<root>.feature.<x>` in every module that has code for it:

1. `core`: the `<X>Handler`, the domain types, an `<Name>SPI` per outbound need, and plain JUnit tests.
2. Each inbound module that drives the feature: a `<Name>Receiver` injecting the Handler. With the [OpenAPI Technique](../techniques/openapi/README.md), first the feature's operations in the module's spec and one generator execution in the module's pom, which writes the feature's Contracts into `<root>.feature.<x>` ([OpenAPI with Quarkus: the generator](../techniques/openapi/quarkus.md#the-generator)).
3. Each outbound module that serves an SPI: a `<Name>Service` implementing it.
4. `app-server`: a `@QuarkusTest` per Receiver and Service, and the channel names and client keys in `application.properties`.
5. `./mvnw verify`.

## Sources

- the supermarket demo: [concepts.md](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/concepts.md), [README](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/README.md#developer-guide), [ArchitectureTest](https://github.com/svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech/blob/07dadee/app-server/src/test/java/org/svenehrke/triptychdemo/devsupport/ArchitectureTest.java)
- the [triptych skill](https://github.com/svene/2026-11-17_ai-skills/tree/544d9fe/plugins/tta/skills/triptych), with `references/technology-module.md` and `references/conformance-check.md`
- the [tta Scaffolder's triptych templates](https://github.com/svene/2026-11-29_tta-scaffolder/tree/60e0702/src/main/resources/templates/triptych)
