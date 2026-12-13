# Project Analysis: multipart-mixed-demo

## Summary

A minimal Quarkus 3.15 application that demonstrates true HTTP streaming
of a `multipart/mixed` response (RFC 2046 §5.1.3), where each part is
rendered from a Qute template and flushed to the client as soon as it is
produced, instead of the whole response being buffered and sent at once.

## What it does

- Exposes `GET /stream`, which returns
  `Content-Type: multipart/mixed; boundary=__________`.
- Exposes `GET /`, an HTML demo page that consumes `/stream` from the
  browser via htmx 4's `hx-multipart` extension, appending each rendered
  part to the page live as it streams in.
- The response body is a reactive `Multi<byte[]>` stream (SmallRye
  Mutiny). It emits 5 parts ("ticks"), one every 2 seconds, driven by
  `Multi.createFrom().ticks()`.
- Each part is rendered from a Qute template (`tick.html`) that shows a
  tick number and the current server time, then wrapped as one MIME body
  part: boundary line, `Content-Type: text/html; charset=UTF-8` header,
  blank line, HTML body.
- After the 5 parts, a closing boundary (`--__________--\r\n`) is
  concatenated onto the stream to properly terminate the multipart
  message.
- Because RESTEasy Reactive streams `Multi<byte[]>` responses using
  chunked transfer-encoding (no `Content-Length` header), each emitted
  chunk is flushed to the client immediately rather than buffered
  server-side.

## Project layout

| Path | Purpose |
|---|---|
| `src/main/java/org/acme/MultipartMixedResource.java` | JAX-RS resource implementing the `/` demo page, the `/stream` endpoint, and part-rendering logic |
| `src/main/resources/templates/MultipartMixedResource/tick.html` | Qute template for a single body part |
| `src/main/resources/templates/MultipartMixedResource/index.html` | Qute template for the htmx demo page that consumes `/stream` via `hx-multipart` |
| `src/main/resources/META-INF/resources/js/htmx.org/4.0.0-beta6/` | Vendored htmx 4 beta + `hx-multipart` extension, served as static resources |
| `src/main/resources/application.properties` | Sets HTTP port (8080) and test port (8081) |
| `src/test/java/org/acme/MultipartMixedResourceStreamingTest.java` | Integration test proving genuine streaming behavior |
| `pom.xml` | Quarkus 3.15.1 project using `quarkus-rest` (RESTEasy Reactive) and `quarkus-rest-qute` |
| `README.md` | Usage instructions and rationale, written from the author's/generator's perspective |

## Key implementation details

- **Fixed boundary**: `BOUNDARY = "__________"` (10 underscores), chosen so it
  won't collide with rendered HTML content.
- **Pacing**: `PART_COUNT = 5` parts, `DELAY_MILLIS = 2000` between them —
  slow enough to make the streaming effect clearly visible to a human
  watching `curl -N`, while still keeping the test suite's total runtime
  reasonable (~10s for the 5 parts).
- **Streaming composition**: `Multi.createBy().concatenating().streams(parts, closingBoundary)`
  concatenates the timed part stream with a single-item stream containing
  the closing boundary, ensuring it's emitted only after all parts complete.
- **Async rendering**: each tick is rendered via `TemplateInstance.createUni()`,
  turned into a `Uni<byte[]>`, and sequenced with `transformToUniAndConcatenate`
  to preserve part ordering while still being non-blocking.

## Testing strategy

The single test (`MultipartMixedResourceStreamingTest`) is specifically
designed to prove the response is *streamed*, not buffered:

1. Uses `HttpClient` with `BodyHandlers.ofInputStream()` (not `ofString()`)
   so it can observe bytes as they arrive on the wire, incrementally.
2. Asserts there is **no** `Content-Length` header — a prerequisite for
   genuine chunked streaming (a fixed length would require the full body
   to be known upfront).
3. Records a timestamp each time a new part's opening boundary line is
   seen, then asserts consecutive timestamps are spaced at least
   `0.6 × DELAY_MILLIS` apart. If the server buffered the whole response
   and sent it at the end, all boundary lines would arrive within
   milliseconds of each other and the test would fail.

## How to run

```bash
./mvnw quarkus:dev        # start the dev server
curl -N http://localhost:8080/stream   # -N disables curl buffering
./mvnw test                # run the streaming-proof test
```

## Notes / caveats

- This is a small, self-contained technical demo/spike rather than a
  production service — there's no persistence, security, or configuration
  beyond the two HTTP ports.
- `index.html` loads htmx 4 (`4.0.0-beta6`) and its `hx-multipart`
  extension, vendored locally under
  `META-INF/resources/js/htmx.org/4.0.0-beta6/` rather than pulled from a
  CDN. htmx 4 is still in beta at the time of writing, so the extension's
  behavior may change — re-check
  https://four.htmx.org/extensions/hx-multipart and re-vendor before
  relying on this outside of a demo.
