# Prototype: Hono behind (issue #88)

Throwaway. It tries out the design of the decisions comment of 2026-12-22 on
[#88](https://github.com/svene/2026-12-06_tta/issues/88), on two projects made by the Scaffolder: `plain` (without
OpenAPI) and `openapi`. FINDINGS.md has the results.

## Regenerate

Scaffolder 1.15.0, Quarkus 3.40.2.1; Java 25, a system Node:

```sh
tta hono-behind-plain   --group-id org.acme --artifact-id shop --package org.acme.shop --no-kafka --no-avro --no-htmx-hono --hono-in-front --validation --no-openapi --playwright --yes --non-interactive
tta hono-behind-openapi --group-id org.acme --artifact-id shop --package org.acme.shop --no-kafka --no-avro --no-htmx-hono --hono-in-front --validation --openapi    --playwright --yes --non-interactive
```

Then `git apply <variant>/changes.patch` in each. It applies to the commit "Add Playwright browser tests".

## Look at it

```sh
./mvnw package -DskipTests
node ui-hono/dist/server.mjs &                                # the Render server, port 3000
java -jar app-server/target/quarkus-app/quarkus-run.jar       # http://localhost:8080
curl localhost:8080/tables                                    # the page Envelope
curl -H 'Accept: text/html' localhost:8080/tables             # the page
```

## Check it

```sh
./mvnw verify
node checks/checks.mjs                                        # up, hanging, stopped, broken, back
cd e2e-playwright && npm ci && npx playwright test            # after ./mvnw package; jar mode only
./mvnw package -DskipTests -Psecurity-check && node checks/security.mjs   # access rules on a Page URL
```

Where to read: `HtmlRenderFilter` and `RenderServerClient` in `inbound-http-json-vm`, `cross/htmlrender/infra`, and
`ui-hono/src/server.ts`.
