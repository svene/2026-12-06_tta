# Prototype: Jablona (issue #93)

Throwaway. It tries out the Technique [Jablona](https://github.com/svene/2026-12-06_tta/blob/main/docs/techniques/jablona/README.md) on a project made by the Scaffolder: the Render server of [Hono behind](https://github.com/svene/2026-12-06_tta/blob/main/docs/techniques/hono-behind/README.md) is replaced by templates in Java that render inside Quarkus. [FINDINGS.md](FINDINGS.md) has the results.

It uses Jablona 0.1.0 and tta-libs 0.5.0, both from Maven Central, and Quarkus 3.40.2.1.

## Regenerate

It starts from the Scaffolder's golden project `hono-behind+validation` at commit [`a50bb079`](https://github.com/svene/2026-11-29_tta-scaffolder/tree/a50bb079/src/test/resources/golden/hono-behind%2Bvalidation), unchanged. No released Scaffolder generated Hono behind on 2026-12-23. `changes.patch` is the whole difference.

In this folder:

```sh
git clone https://github.com/svene/2026-11-29_tta-scaffolder.git /tmp/tta-scaffolder
for d in original jablona; do
  mkdir -p /tmp/shop/$d
  git -C /tmp/tta-scaffolder archive a50bb079 'src/test/resources/golden/hono-behind+validation' | tar -x --strip-components=5 -C /tmp/shop/$d
done
patch=$PWD/changes.patch
cd /tmp/shop/jablona && git init -q && git apply "$patch"
```

## Build it

Java 25. Maven installs Node itself, for the browser bundle.

```sh
sh mvnw verify
```

## Look at it

```sh
java -jar app-server/target/quarkus-app/quarkus-run.jar       # http://localhost:8080
curl localhost:8080/tables                                    # the page Envelope
curl -H 'Accept: text/html' localhost:8080/tables             # the page
```

The dev loop: `sh mvnw compile quarkus:dev -pl app-server -am`.

Where to read: `HtmlRenderFilter`, `HtmlRenderer`, `UiComponent` and `Shell.jablona` in `inbound-http-json-vm`, `cross/htmlrender/infra`; `OrderUiReceiver` and the templates next to it in `feature/order`; `JablonaConventionsTest` in `app-server`.

## Compare it with the original

Build both (`sh mvnw package -DskipTests`), then, from this folder:

```sh
bash checks/start.sh /tmp/shop/original /tmp/shop/jablona 6s   # needs a system Node
node checks/http.mjs                                           # in a second terminal: 6,321 answers
```

Each run needs a fresh start, since the data is in memory. For the browser, start both with `3s`; in a folder with Playwright (`npm i playwright && npx playwright install chromium`), run `node <this folder>/checks/browser.mjs en-US`, and after another fresh start the same with `de-DE` (`CHROMIUM=<path>` uses another Chromium than Playwright's). Both scripts write their details next to the scripts.
