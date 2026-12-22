# OpenAPI with Quarkus

How the [OpenAPI Technique](README.md) is realised with Quarkus REST and Maven. Versions as of the prototypes (2026-12): Quarkus 3.33, openapi-generator 7.28.0, swagger-request-validator 3.0.0. The per-Technology parts: [HTTP with a JSON API](../../technologies/http-jsonapi/openapi.md), [HTTP with JSON view models](../../technologies/http-json-vm/openapi.md).

## Where the files are

| Where | What |
|---|---|
| Technology module, `src/main/openapi/<module>.yaml` | the spec, committed |
| Technology module, `target/generated-sources/openapi/` | the generated Contracts, each in its feature slice (`<root>.feature.<x>`) |
| Technology module, feature and cross slices | the Wire types (records) and the Receivers, as without the Technique |
| Technology module, test `<root>.cross.contract` | `WireTypeStructureTest` (layer 2) |
| assembly module, test `<root>.cross.contract` | `Contract`, `ContractFilter`, `ContractCallback`, `InvalidInput`, `RequiredFieldsTest` (layer 3), `ContractCoverageTest` (layer 5) |
| assembly module, `src/main/resources/application.properties` | Swagger UI |
| CI | the breaking-change check |

The contract test code is copied into each project, not shared as a library: it is about 350 lines, and a project adapts it (which media types, which error shape its `400` has).

## The generator

`openapi-generator-maven-plugin`, goal `generate`, in each Technology module that has a spec. The configuration the module shares sits at plugin level; each feature gets one execution that sets only its tags and its package ([ADR 0008](../../adr/0008-contracts-in-their-feature-slice.md)):

```xml
<plugin>
  <groupId>org.openapitools</groupId>
  <artifactId>openapi-generator-maven-plugin</artifactId>
  <version>7.28.0</version>
  <configuration>
    <inputSpec>${project.basedir}/src/main/openapi/inbound-http-jsonapi.yaml</inputSpec>
    <generatorName>jaxrs-spec</generatorName>
    <library>quarkus</library>
    <apiNameSuffix>Contract</apiNameSuffix>
    <generateModels>false</generateModels>
    <generateSupportingFiles>false</generateSupportingFiles>
    <generateApiTests>false</generateApiTests>
    <generateApiDocumentation>false</generateApiDocumentation>
    <schemaMappings>
      PurchaseRequest=com.example.shop.feature.purchase.PurchaseRequest,
      PurchaseResult=com.example.shop.feature.purchase.PurchaseResult,
      ProblemDetail=io.github.svene.tta.http.ProblemDetail,
      InvalidInputProblem=io.github.svene.tta.http.ProblemDetail
    </schemaMappings>
    <typeMappings>integer=String,number=String,boolean=String,integer+typed=Integer</typeMappings>
    <configOptions>
      <interfaceOnly>true</interfaceOnly>
      <returnResponse>true</returnResponse>
      <useTags>true</useTags>
      <useJakartaEe>true</useJakartaEe>
      <useBeanValidation>false</useBeanValidation>
      <useSwaggerAnnotations>false</useSwaggerAnnotations>
      <hideGenerationTimestamp>true</hideGenerationTimestamp>
      <sourceFolder>src/gen/java</sourceFolder>
    </configOptions>
  </configuration>
  <executions>
    <execution>                                   <!-- one per feature -->
      <id>contracts-purchase</id>
      <goals><goal>generate</goal></goals>
      <configuration>
        <apisToGenerate>Purchase</apisToGenerate>
        <apiPackage>com.example.shop.feature.purchase</apiPackage>
      </configuration>
    </execution>
  </executions>
</plugin>
```

- **One execution per feature**, with id `contracts-<x>`. `apisToGenerate` names the feature's tags, comma-separated (`ReservationUi,ReservationAction` for a page and its Actions); `apiPackage` is the feature's slice. The plugin-level configuration has no `apiPackage`.
- **`apisToGenerate` is not checked by the generator.** A misspelled or missing tag generates nothing, without a warning; the build then fails at compile time, because the Receiver cannot find `<X>Contract`. A tag that no execution names and no Receiver implements goes unnoticed.
- **All executions write into one `target/generated-sources/openapi`**, so the IDE sees one generated source root. Each keeps its own checksum file (`.openapi-generator/<spec>-<execution id>.sha256`), so they do not collide. The first execution takes under a second, mostly warm-up; each further one about 40 to 65 ms.
- **`interfaceOnly`, `generateModels=false`** and the other `false`s: only the Contracts are generated.
- **`hideGenerationTimestamp`**: no date in the Contracts' `@Generated`, so the build is reproducible and regenerating an unchanged spec changes no file.
- **`useTags`**: one interface per tag, so one per feature; without it the generator groups by the first path segment.
- **`apiNameSuffix`** is a parameter of the plugin, not a `configOption`; inside `configOptions` it is ignored. Tag `Purchase` gives `PurchaseContract`.
- **`returnResponse`**: every method returns `jakarta.ws.rs.core.Response`, so the Receiver sets the status, headers and media type of each answer.
- **`schemaMappings`** is the one place that links a schema to its record, by fully qualified name. The generated signature then names the record: `Response purchase(com.example.shop.feature.purchase.PurchaseRequest purchaseRequest)`. Map every schema an operation names directly, response bodies too: the Contract imports each of them, even though the method returns `Response`, and an unmapped one is imported from the generator's model package (`org.openapitools.model`), which does not exist. So a forgotten mapping fails the compile. A problem schema that extends `ProblemDetail` (`InvalidInputProblem`, a Business rule's `409`) maps to the record `ProblemDetail`; unmapped, it would be generated as a model class. Schemas only nested inside others need no mapping. The value may span lines, comma-separated.
- **`typeMappings`** apply to what the generator writes itself, the parameters: path, query, header and form parameters become `String` (the Text wire type), unless the spec says `format: typed`. Records are hand-written, so their field types are checked by the structural test instead.

A generated Contract:

```java
@Path("/api/purchases")
public interface PurchaseContract {
    @POST
    @Consumes({"application/json"})
    @Produces({"application/json", "application/problem+json"})
    Response purchase(com.example.shop.feature.purchase.PurchaseRequest purchaseRequest);
}
```

The Receiver:

```java
@ApplicationScoped
public class PurchaseReceiver implements PurchaseContract {
    private final PurchaseHandler handler;
    PurchaseReceiver(PurchaseHandler handler) { this.handler = handler; }

    @Override
    public Response purchase(PurchaseRequest request) { … }   // parse, call the Handler, answer each documented status
}
```

Quarkus REST takes the JAX-RS annotations from the implemented interface; the Receiver repeats none of them. The unreadable-body `@ServerExceptionMapper` methods stay on the Receiver ([HTTP JSON API with validation](../../technologies/http-jsonapi/validation.md#both-a-body-that-cannot-be-read)).

## Serving the spec

The Technology module packs its spec as a static resource:

```xml
<build>
  <resources>
    <resource><directory>src/main/resources</directory></resource>
    <resource>
      <directory>src/main/openapi</directory>
      <targetPath>META-INF/resources/openapi</targetPath>
    </resource>
  </resources>
</build>
```

Quarkus serves `META-INF/resources` of every jar on the classpath, so the running application answers `GET /openapi/inbound-http-jsonapi.yaml` with the committed file, in every profile. A spec per module, each named after its module, so the files never collide.

The assembly module adds `quarkus-smallrye-openapi` for Swagger UI only:

```properties
# the committed specs are served as static files; nothing is scanned or generated
mp.openapi.scan.disable=true
quarkus.smallrye-openapi.enabled=false
quarkus.swagger-ui.urls.jsonapi=/openapi/inbound-http-jsonapi.yaml
quarkus.swagger-ui.urls.json-vm=/openapi/inbound-http-json-vm.yaml
quarkus.swagger-ui.urls-primary-name=jsonapi
```

Swagger UI (`/q/swagger-ui/`) runs in dev and test only, its default, and lists both specs. `quarkus.smallrye-openapi.enabled=false` removes `/q/openapi`, so there is no generated spec to confuse with the committed ones.

Rejected: SmallRye's `quarkus.smallrye-openapi.additional-docs-directory` serves a static spec at `/q/openapi`, but it reads one directory of one jar, and it merges everything into one document, where two modules' schemas of the same name would collide.

## The contract test

### Layer 2: `WireTypeStructureTest`

A plain JUnit test in the Technology module (needs `io.swagger.parser.v3:swagger-parser` in test scope). It reads `src/main/openapi/<module>.yaml` and the module's compiled records, and checks, for every schema in `components.schemas`:

- a record with the schema's name exists in the module, or is a Wire type of a [Shared library](../../../GLOSSARY.md#structure) that the test lists (`ProblemDetail` from `tta-http`), and every record of the module's feature and cross slices has a schema (records that are not Wire types are listed in the test as exceptions). A top-level record's name is its simple name; a nested record's is its enclosing records' names and its own, joined (`ProblemDetail.Error` → `ProblemDetailError`);
- a schema that is an `allOf` starting with a `$ref` is checked as the referenced schema, and needs no record of its own (a Business rule's problem, [HTTP JSON API with OpenAPI](../../technologies/http-jsonapi/openapi.md#errors-in-the-spec));
- the record's components are exactly the schema's properties. One exception: a `Map` component annotated `@JsonAnyGetter` stands for every property that is not a component, and is allowed only when the schema has `additionalProperties: true` (swagger-parser reads OpenAPI 3.1's `true` there as a schema, not a `Boolean`; the test accepts both);
- each component's type is the one the schema implies:

  | Schema | Record the system reads | Record the system writes |
  |---|---|---|
  | `integer`, `number`, `boolean` | `String` | `int` (`long` for `int64`), `BigDecimal`, `boolean` |
  | the same with `format: typed` | `Integer`, `BigDecimal`, `Boolean` | as above |
  | `string` | `String` (`URI` for `format: uri`) | the same |
  | `array` of X | `List<X>` | `List<X>` |
  | `$ref: X` | the record `X` | the record `X` |

- a primitive component's property is `required`.

"Read" means reachable from a request body. A record used both ways is read, so text. The test is spec-driven: it has no per-feature code.

### Layers 3 to 5, in the assembly module

The assembly module has the booted tests, so the rest is there, in its test slice `cross.contract`. Test dependencies: `com.atlassian.oai:openapi-request-validator-restassured` 3.0.0 (it brings the validator and swagger-parser).

- **`Contract`**: one instance per spec, loaded from the classpath (`META-INF/resources/openapi/<module>.yaml`, the file the module packed). Each holds the parsed spec and an `OpenApiInteractionValidator`. It records the exchanges seen, as `<VERB> <path template> <status>`, and lists the documented ones (every operation × every response status of the spec).
- **`ContractFilter`**: a RestAssured `Filter`. For each exchange it picks the spec whose paths match the request path, validates the request (unless the test is an [Invalid-input test](../../../GLOSSARY.md#boundary)) and the response, and records the exchange. A request that matches no spec is recorded as undocumented. Requests to `/openapi/*` (the served specs) and `/q/*` (Quarkus' own endpoints) are ignored: they belong to no module's API. The validator's RestAssured adapter drops form parameters, so a form request is handed over as a `SimpleRequest` with the urlencoded body.
- **`ContractCallback`**: a `QuarkusTestBeforeEachCallback`, registered in `META-INF/services/io.quarkus.test.junit.callback.QuarkusTestBeforeEachCallback`. Before each `@QuarkusTest` method it adds the filter to RestAssured once and notes whether the test method or class is annotated `@InvalidInput`. So every booted test is validated without a change to it.
- **`@InvalidInput`**: on a test method or class that sends input the spec forbids, on purpose. Its requests are not validated, and its exchanges are not counted as undocumented; its responses are validated when the spec documents their operation and status, and skipped otherwise (a global mapper's `405`, an unknown path).
- **`RequiredFieldsTest`** (layer 3, `@QuarkusTest @InvalidInput`): a `@TestFactory` that, for every operation with a request body and every required property of its schema, sends the schema's `example` without that property and expects `400`. It then checks that the problem's `errors[].pointer` names the property, for the JSON API and the view models alike (before [ADR 0005](../../adr/0005-form-errors-are-problem-details.md), the view models' form envelope had the property as a key of its `errors`). A request schema without an `example` is a failing test of its own.
- **`ContractCoverageTest`** (layer 5, `@QuarkusTest`, `@Order(Integer.MAX_VALUE)`): documented minus seen must be empty (no test exercised them), and seen minus documented must be empty (not in the spec). It runs after every other test class of its test profile through `src/test/resources/META-INF/microprofile-config.properties`:

  ```properties
  quarkus.test.class-orderer=org.junit.jupiter.api.ClassOrderer$OrderAnnotation
  ```

  Quarkus's own class orderer keeps the test profiles apart and uses this one inside each; classes without `@Order` keep their relative order before it. Not `junit-platform.properties`: setting `junit.jupiter.testclass.order.default` there replaces Quarkus's orderer, and Quarkus refuses to run a suite with test profiles ("Critical failure. Quarkus tests would fail with corrupted application errors."). The tests of other profiles (the Avro ones, say) run after it in an instance of their own, so it sees only the exchanges of the tests without a profile, which are all the HTTP ones. Run alone (`-Dtest=…`), it fails, because nothing was seen; run it only with the full suite, or exclude it with a tag in the quick suite ([Quarkus + Maven: Tests](../../architecture/quarkus-maven.md#tests)).

A failing traffic check names the exchange (`POST /api/purchases -> 201`) and each of the validator's complaints, with its key (`validation.response.body.schema.required`, say) and message.

## The breaking-change check

[oasdiff](https://github.com/oasdiff/oasdiff) in CI, for each spec that changed, against the main branch:

```sh
git show origin/main:inbound-http-jsonapi/src/main/openapi/inbound-http-jsonapi.yaml > /tmp/base.yaml
oasdiff breaking /tmp/base.yaml inbound-http-jsonapi/src/main/openapi/inbound-http-jsonapi.yaml --fail-on ERR
```

`ERR` is a change that breaks a caller; `WARN` (a removed optional field, say) is printed but does not fail. A spec that is new on the branch has no base and is skipped. The GitHub Action [`oasdiff/oasdiff-action`](https://github.com/oasdiff/oasdiff-action) does the same.

## Sources

See the [Technique](README.md#sources).
