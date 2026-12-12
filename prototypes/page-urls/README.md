# Prototype: Page URLs with htmx 4 (issue #19)

Throwaway. It answers which URL htmx 4 re-fetches when the pushed Page URL differs, for the design decided in #20.
FINDINGS.md has the results.

## Regenerate

Scaffolder main at 3fdafb2 (0.16.1-SNAPSHOT), built with `./mvnw package -DskipTests`:

```sh
J=<scaffolder>/target/tta-scaffolder.jar
java -jar $J hh  --group-id org.acme --package org.acme.hh  --java 25 --no-kafka --htmx-hono --no-hono-in-front --no-validation --openapi --playwright --yes --non-interactive
java -jar $J hif --group-id org.acme --package org.acme.hif --hono-in-front --no-openapi --playwright --yes --non-interactive
```

## Apply

- htmx-hono: `cd hh && git apply ../htmx-hono/changes.patch`. Full copies of the two new files are next to it.
  `-Dproto.boost=plain|inherited|none` picks the attribute on `<nav>`.
- Hono in front: `cd hif && git apply ../hono-in-front/changes.patch`. `PROTO_BOOST=plain|inherited|none` on the Front
  server picks the attribute on `<nav>`.
- Build each with `./mvnw -B -q package -DskipTests`, then `npm install` in `e2e-playwright/`.

## Observe

`observe/run-hh.sh <variant>` and `observe/run-hif.sh <variant>` start the jars on ports 8091 (hh) and 8092/8093 (hif),
run `observe/observe.mjs` (Playwright, playwright-core of the project's e2e-playwright), and stop the processes they
started. Their paths are hard-coded to the run's tmp directory: adjust `P`. Output is in `out/`.
