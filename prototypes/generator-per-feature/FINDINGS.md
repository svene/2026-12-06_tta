# THROWAWAY PROTOTYPE: one generator run per feature

> This directory is a throwaway prototype on the branch `prototype/generator-per-feature`. It is never merged. It
> answers the wayfinder ticket "One generator run per feature" (#17, map #13 "Contracts beyond HTTP"). Nothing here is
> a rule of TTA.

## The question

In a project made by the Scaffolder, what does the pom look like with one generator run per feature, what does it cost
in build time, and what does the architecture test then check?

`shop/` is a project made by the tta Scaffolder 0.16.0 (Quarkus 3.40.1.2, Java 25, openapi-generator 7.28.0, ArchUnit
1.4.2), changed by hand. The Scaffolder command:

```
tta shop --group-id org.acme --artifact-id shop --package org.acme.shop --java 25 --no-kafka --htmx-hono \
  --no-hono-in-front --validation --openapi --no-playwright --yes --non-interactive
```

Two modules have Contracts. `inbound-http-jsonapi` has one tag (`Reservation`). `inbound-http-json-vm` has four tags
for two features (`ReservationUi`, `ReservationAction`, `FrontendDemoUi`, `FrontendDemoAction`). `./mvnw verify` is
green: 84 tests in `app-server`, `ArchitectureTest` 8 of 8.

`scripts/` holds the measuring scripts: `timeit.sh` (generation and verify times), `archcheck.sh` (only
`ArchitectureTest`), and `add_synthetic.py` (adds synthetic features `synthNN` to `inbound-http-jsonapi`, for either
layout).

## Verdict

It works, and it is cheap. Each module keeps one spec. Each feature gets one execution of the generator, which picks
its tags with `apisToGenerate` and writes its Contracts into `feature.<x>`. No cross slice then uses a feature slice,
so the exception to the slice direction goes away. The architecture test can check the direction and slice cycles
without an exception, and both rules fail on a violation. The cost is about 40 ms of generation per feature, which is
lost in the noise of `verify`, and 8 pom lines per feature and module.

## The pom

Before: one execution per module, all Contracts into one cross slice (`cross.htmlrender.app` here, `cross.jsonapi` in
the JSON API module).

```xml
<executions>
  <execution>
    <id>contracts</id>
    <goals><goal>generate</goal></goals>
    <configuration>
      <inputSpec>${project.basedir}/src/main/openapi/inbound-http-json-vm.yaml</inputSpec>
      <apiPackage>org.acme.shop.cross.htmlrender.app</apiPackage>
      <apiNameSuffix>Contract</apiNameSuffix>
      <schemaMappings>...</schemaMappings>
      <typeMappings>...</typeMappings>
      <configOptions>... <useTags>true</useTags> ...</configOptions>
    </configuration>
  </execution>
</executions>
```

After: the shared configuration moves up to the plugin, without `apiPackage`. Each execution sets only its tags and
its package. A feature with two tags (Ui and Action) is one execution with two tags.

```xml
<configuration>
  <inputSpec>${project.basedir}/src/main/openapi/inbound-http-json-vm.yaml</inputSpec>
  <apiNameSuffix>Contract</apiNameSuffix>
  <schemaMappings>...</schemaMappings>      <!-- unchanged -->
  <typeMappings>...</typeMappings>          <!-- unchanged -->
  <configOptions>... <useTags>true</useTags> ...</configOptions>
</configuration>
<executions>
  <execution>
    <id>contracts-reservation</id>
    <goals><goal>generate</goal></goals>
    <configuration>
      <apisToGenerate>ReservationUi,ReservationAction</apisToGenerate>
      <apiPackage>org.acme.shop.feature.reservation</apiPackage>
    </configuration>
  </execution>
  <execution>
    <id>contracts-frontenddemo</id>
    <goals><goal>generate</goal></goals>
    <configuration>
      <apisToGenerate>FrontendDemoUi,FrontendDemoAction</apisToGenerate>
      <apiPackage>org.acme.shop.feature.frontenddemo</apiPackage>
    </configuration>
  </execution>
</executions>
```

The JSON API module has the same shape with one execution, `Reservation` into `feature.reservation`. All executions
write into the same `target/generated-sources/openapi`; each keeps its own checksum file
(`.openapi-generator/<spec>-<execution id>.sha256`), so they do not collide. The IDE still sees one generated source
root. The Receivers lose their `import ...cross.<y>.<X>Contract`, since the Contract is now in their own package.
Nothing else in the Java code changed.

## The architecture rules

Before (`TriptychArchitecture` from the Scaffolder): SPIs are public interfaces; every role class sits under `feature`
or `cross`; feature slices do not depend on each other. **There was no rule for the direction cross to feature, and no
cycle rule.** The exception the docs describe was never written into the test; the test simply did not check the
direction.

After: two rules added to `TriptychArchitecture`, with no exception.

```java
noClasses().that().resideInAPackage(crossBucketPackage())
    .should().dependOnClassesThat().resideInAPackage(featureBucketPackage()),
slices().matching(config.rootPackage() + ".(*).(*)..").namingSlices("$1.$2").should().beFreeOfCycles()
```

What they report:

| Layout | Result |
|---|---|
| today's layout (Contracts in a cross slice) | fails, 2 violations: `cross.jsonapi.ReservationContract` names `feature.reservation.ReservationRequest`, and the cycle `cross.jsonapi -> feature.reservation -> cross.jsonapi` (the Receiver implements the Contract and uses `cross.jsonapi.JsonInputErrors`) |
| one run per feature | passes, `ArchitectureTest` 8 of 8 |
| plus a cross class with a parameter of type `feature.reservation.ReservationFormVM` | fails, 1 violation (direction) |
| plus `cross.devreload` and `cross.htmlrender` using each other | fails, 1 violation: `Cycle detected: cross.devreload -> cross.htmlrender -> cross.devreload` |

Both deliberate violations were removed again; `shop/` has neither.

The json-vm Contracts never broke the direction, even in today's layout. With `returnResponse` and form parameters,
they name no feature type: every method takes `@FormParam String` values and returns `Response`. Only a Contract that
names a Wire type (a JSON request body) depends on its feature.

## Timing

`generate-sources` with npm skipped (wall time, and the summed time of the generator executions from the Maven log),
and a full `./mvnw verify`. Two runs each, on one machine, warm Maven repository.

| Layout | Features with Contracts | Executions | generate-sources wall | generator time | verify wall |
|---|---|---|---|---|---|
| one run per module (today) | 2 | 2 | 2.23 s / 2.08 s | 1.00 s / 0.85 s | 17.66 s / 17.23 s |
| one run per feature | 2 | 3 | 2.35 s / 2.16 s | 1.11 s / 0.95 s | 17.15 s / 17.45 s |
| one run per module, 10 features in jsonapi | 11 | 2 | 2.27 s / 2.31 s | 1.00 s / 0.99 s | 17.92 s / 18.45 s |
| one run per feature, 10 features in jsonapi | 11 | 12 | 2.64 s / 2.69 s | 1.38 s / 1.37 s | 18.70 s / 18.10 s |

The 10-feature rows add 9 synthetic features to the JSON API module, each with a tag, a GET, a record, a Receiver and a
`@QuarkusTest`. Per execution (second run, 10 features): the first execution in the build takes 0.84 s, the plugin
warming up; every further one takes 40 to 65 ms. So the cost is about 40 ms per feature: 0.4 s of generation at 10
features. The verify times differ by less than the spread between runs.

## What adding a feature costs

| Step | one run per module | one run per feature |
|---|---|---|
| spec: tag, operations, schemas | yes | yes |
| `schemaMappings`: one line per schema | yes | yes |
| pom: an execution (8 lines) | no | yes, in every module with Contracts for the feature (2 poms for a feature with a JSON API and a UI) |
| Receiver imports the Contract | yes, from the cross slice | no, same package |

Forgetting the execution, or a typo in `apisToGenerate`, fails loudly but late. The generator itself says nothing (no
warning) and generates nothing for that tag. The Receiver then does not compile: `cannot find symbol: class
ReservationContract`. A tag that no execution names, with no Receiver, would go unnoticed by the build.

## The Scaffolder's tooling and skills

- The templates change: the two `pom.xml.mustache` files (`http-jsonapi` and `http-json-vm`), the Receiver templates
  (no import), `TriptychArchitecture` (the two rules), the README section on OpenAPI, and every golden file and
  `verify-fails` case that contains those.
- `ttaw diff --add openapi` would print the new pom shape; nothing else in `ttaw` changes.
- The `tta:triptych` skill says nothing about OpenAPI or Contracts in "Feature slices"; neither does the `htmx-hono`
  skill. Today a new feature with Contracts needs no pom step, so the gap does not show. With one run per feature it
  does: the skill's step 2 needs "add the tag to the module's spec and an execution to its pom". The skill's
  conformance check would also list a Contract outside its feature slice.

## Surprises

- The exception in the docs was never checked; the Scaffolder's test had no cross-to-feature rule at all.
- Only the JSON API Contract broke the direction; the json-vm Contracts name no feature type.
- Today's layout already has a slice cycle (`cross.jsonapi` and `feature.reservation`); a cycle rule finds it at once.
- `apisToGenerate` with a wrong tag is silent in the generator; the compiler catches it.
- The first generator execution carries about 0.8 s of warm-up; later ones are cheap.

## Docs that would change

- `GLOSSARY.md`, Contract: "It lives in the module's cross slice" becomes "in its feature's slice".
- `docs/techniques/openapi/README.md`, Rules: "generated in one cross slice of the module ... the one exception to the
  slice direction" goes.
- `docs/architecture/README.md`, Slices: "The one exception is generated code that describes features" goes, and the
  rule gains "no cycle between slices".
- `docs/techniques/openapi/quarkus.md`: the pom and where the files are.
- `docs/architecture/quarkus-maven.md`: the two new rules in the list of `ArchitectureTest`'s rules.
- The generated project's README (the OpenAPI entry says the Contracts go into `cross.jsonapi` and
  `cross.htmlrender.app`); it is left unchanged in `shop/`.
