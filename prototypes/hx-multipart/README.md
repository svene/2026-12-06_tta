# multipart-mixed-demo

Minimal Quarkus app that streams an `RFC 2046 §5.1.3` `multipart/mixed`
HTTP response, with each part rendered via Qute.

## Run it

```bash
./mvnw quarkus:dev
```

Then either open it in a browser, or watch the raw stream from the
terminal.

### In a browser

Open `http://localhost:8080/` and click **Start stream**. The page issues
one `GET /stream` request and renders each part as it arrives — you'll see
a new tick appear roughly every `DELAY_MILLIS` (currently 100ms, for
`PART_COUNT` = 200 ticks, so about 20 seconds total), not all at once at
the end.

### From the terminal

```bash
curl -N http://localhost:8080/stream
```

`-N` disables curl's own output buffering so you can see the parts arrive
live, at the same pace as above.

## What's in here

- `src/main/java/org/acme/MultipartMixedResource.java` — the JAX-RS resource.
  `GET /stream` returns `Multi<byte[]>`; RESTEasy Reactive flushes each
  emitted `byte[]` to the client as soon as it's produced (chunked
  transfer-encoding), rather than buffering the whole response. `GET /`
  serves an HTML demo page.
- `src/main/resources/templates/MultipartMixedResource/tick.html` — the Qute
  template used to render each part's HTML body.
- `src/main/resources/templates/MultipartMixedResource/index.html` — a demo
  page that consumes `/stream` from the browser using htmx 4's
  `hx-multipart` extension (https://four.htmx.org/extensions/hx-multipart),
  appending each part to the page as it arrives. htmx 4 is still in beta,
  so treat the vendored version as a snapshot, not a pin.
- `src/main/resources/META-INF/resources/js/htmx.org/4.0.0-beta6/` —
  vendored htmx 4 (`htmx.js`) and its `hx-multipart` extension
  (`ext/hx-multipart.js`), served as static resources rather than pulled
  from a CDN.
- `src/test/java/org/acme/MultipartMixedResourceStreamingTest.java` — proves
  the response is genuinely streamed, not buffered and sent all at once.

## How the browser demo page works

`index.html` (served at `GET /`) is a plain HTML page rendered by Qute; it
doesn't itself do any streaming logic. All the interesting behavior comes
from htmx 4's `hx-multipart` extension:

```html
<script src="/js/htmx.org/4.0.0-beta6/htmx.js"></script>
<script src="/js/htmx.org/4.0.0-beta6/ext/hx-multipart.js"></script>

<button hx-get="/stream" hx-target="next output" hx-swap="afterbegin">
    Start stream
</button>
<output></output>
```

- Both scripts are vendored locally under
  `src/main/resources/META-INF/resources/js/htmx.org/4.0.0-beta6/` (not
  loaded from a CDN), following the same layout used for htmx 2 in other
  projects. `hx-multipart` auto-registers just by being loaded — unlike
  htmx 1.x extensions, no `hx-ext="multipart"` attribute is needed.
- Clicking the button fires a normal htmx `GET /stream` request. The
  extension recognizes the `Content-Type: multipart/mixed` response and,
  instead of waiting for the whole body and swapping it in once, splits
  the response on the MIME boundary and performs one swap per part, as
  each part's bytes actually arrive on the wire.
- Each swap follows ordinary `hx-target`/`hx-swap` rules — here,
  `hx-target="next output"` points at the following `<output>` element,
  and `hx-swap="afterbegin"` inserts each new tick at the *top* of that
  element, so the most recent tick is always shown first.
- Because the server (`streamParts()`) emits parts via chunked
  transfer-encoding rather than buffering the full response, the page
  visibly updates part by part instead of all at once at the end — the
  same underlying streaming behavior the `curl -N` example and the
  integration test both rely on, just observed through the DOM instead of
  raw bytes.

## Run the test

```bash
./mvnw test
```

### How the test proves streaming

It issues the request with `java.net.http.HttpClient`, using
`BodyHandlers.ofInputStream()` so it can read the response body
incrementally as bytes arrive on the wire (unlike `ofString()`, which only
returns once the entire body has already been fully read).

It records a timestamp every time a new part's boundary line is observed,
then asserts that consecutive timestamps are spaced roughly `DELAY_MILLIS`
apart — matching the pace at which the server actually emits parts. If the
server were buffering the whole response and writing it out at the end,
all boundary lines would arrive within milliseconds of each other, and the
test would fail.

It also asserts there's no `Content-Length` header, since chunked
transfer-encoding (implied absence of `Content-Length`) is a prerequisite
for genuine streaming — a `Content-Length` would mean the full body size
had to be known upfront.
