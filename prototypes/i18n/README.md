# Prototype: a language switcher and a Message catalog (issue #62)

Throwaway. It tries out the i18n design decided in #72–#76 and #69 in a project made by the Scaffolder, in both UIs:
the `lang` cookie and the `<select>` switcher, the MF2 catalogs and how they are delivered, the two generation stages,
and `t()` in templates. FINDINGS.md has the results.

## Regenerate

Scaffolder 1.11.0 (`jbang --fresh tta@svene`), Quarkus 3.40.2.1, Hibernate Validator 9.1.5.Final:

```sh
jbang tta@svene hh  --group-id org.acme --artifact-id hh  --package org.acme.hh  --no-kafka --no-avro --htmx-hono --no-hono-in-front --validation --no-openapi --playwright --yes --non-interactive
jbang tta@svene hif --group-id org.acme --artifact-id hif --package org.acme.hif --no-kafka --no-avro --no-htmx-hono --hono-in-front --validation --no-openapi --playwright --yes --non-interactive
```

## Apply

- htmx + Hono: `cd hh && git apply ../htmx-hono/changes.patch`. The patch applies to the commit "Add Playwright browser tests".
- Hono in front: `cd hif && git apply ../hono-in-front/changes.patch`. It applies to the same commit.
- Then `npm install` in `inbound-http-json-vm/` (for `messageformat` 4.1.0) and in `e2e-playwright/`. Then run
  `./mvnw -B verify`.
- Stage 1 (`proto-i18n/stage1.mjs`) reads Hibernate Validator's jar from `~/.m2`. That is a stand-in for `tta-i18n`.

## Observe

`cd e2e-playwright && E2E_SERVER=jar npx playwright test tests/proto-i18n.spec.ts --reporter=line`. The spec prints the
measurements quoted in FINDINGS.md: the order of the requests, the headers, the cookie and the time to the first heading.
