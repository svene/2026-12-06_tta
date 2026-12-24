# htmx bugs found

Bugs and weak spots in htmx 4 that the [server push](../techniques/choosing-server-push.md) prototypes ran into. Nothing here has been reported upstream. Whether and when to report each one is a manual decision.

Each entry gives what happens, the cause in the code, how TTA works around it, and a fix proposal for htmx.

| # | Where | Version | Effect | TTA workaround | Reported |
|---|---|---|---|---|---|
| 1 | Build of `dist/htmx.js` + `hx-multipart` | 4.0.2 | A JSON `HX-Trigger` or `HX-Location` in a part throws and ends the stream | Shim in `hx-ui-events` | no |
| 2 | `hx-sse` reconnect | 4.0.2 | A reconnect that lands on a login page counts as connected and loops | 401 + `HX-Refresh` for htmx requests | no |
| 3 | `hx-sse` in Firefox | 4.0.2 | Only one tab gets a stream of a URL | `cache: "no-store"` set in `hx-ui-events` | no |

## 1. `htmx.__HCON` is undefined in the dist build, so hx-multipart cannot parse JSON part headers

Found in [#25](https://github.com/svene/2026-12-06_tta/issues/25) (prototype branch `prototype/hx-multipart` @ 74bcbd2).

**What happens.** A part whose `HX-Trigger` starts with `{`, such as `HX-Trigger: {"OrderChanged":{"id":"4711"}}`, makes hx-multipart fire `htmx:multipart:error` with `Cannot read properties of undefined (reading 'parse')`. The stream ends, and every later part is lost. The same goes for a JSON `HX-Location` or one with options (`/[\s,]/`). A plain `HX-Trigger: OrderChanged` works, but the event has no detail.

**Cause.**

- `src/htmx.js` declares `__HCON = HCON` as a field of the `Htmx` class, and `src/ext/hx-multipart.js` reads it as `htmx.__HCON.parse(…)` in `runPartActions`.
- The `build:iife` script makes `dist/htmx.js` with `sed -e 's/__/#/g'` (keeping only `__proto__`). The field becomes the private `#HCON`, so `htmx.__HCON` is `undefined` in every dist file: `htmx.js`, `htmx.min.js`, `htmx.esm.js` and `htmax.js`.
- The source tree works, so tests that load `src/htmx.js` do not see it.
- hx-multipart is the only shipped extension that reads an `htmx.__` member.

**Minimal repro.** Serve this as `multipart/mixed; boundary=B` in answer to an `hx-get`, with the hx-multipart extension loaded:

```
--B
HX-Trigger: {"Ping":{"id":"1"}}
HX-Reswap: none


--B
Content-Type: text/html

<p>never swapped</p>
--B--
```

Expected: `Ping` fires with `detail.id == "1"`, then the paragraph is swapped. Actual: `htmx:multipart:error`, nothing swapped.

**TTA workaround.** The `hx-ui-events` extension bridges the parser it already gets from the extension API, and does nothing once htmx is fixed:

```javascript
init: (api) => { htmx.__HCON ??= api.HCON; }
```

**Fix proposal.** In `hx-multipart.js`, use the internal API it already stores in `init` (`api = internalAPI`): replace both `htmx.__HCON.parse(…)` with `api.HCON.parse(…)`. `api.HCON` is part of the documented extension API, so no core member needs to stay public. A regression test should run the extension tests against `dist/htmx.js`, or at least grep the shipped extensions for `htmx.__`.

## 2. hx-sse reconnect treats any `ok` response as a stream

Found in [#29](https://github.com/svene/2026-12-06_tta/issues/29) (prototype branch `prototype/session-expiry` @ bbd3053).

**What happens.** After the session expires, a dropped channel reconnects. Form auth answers with a 302 to the login page; `fetch` follows it to a `200 text/html`. hx-sse counts that as a connection: it fires `htmx:sse:after:connection`, resets `connection.attempt` (so the backoff starts over), reads the HTML as an empty event stream, which ends at once, and reconnects. In the prototype the login page was fetched 18 times in 10 s, and each round fired `ChannelOpened`, so every component on the page fetched again.

**Cause.** The reconnect loop in `hx-sse.js` checks only `currentResponse.ok`. The first connection is safer: `htmx_before_response` takes over only when the Content-Type includes `text/event-stream`. hx-multipart's reconnect does check the Content-Type and reports a mismatch as `htmx:multipart:error`.

**TTA workaround.** The server answers a request with `HX-Request: true` and no session with `401` + `HX-Refresh: true` instead of the 302; a navigation keeps the 302. hx-sse then fires `htmx:sse:error` with `status: 401`, and `hx-ui-events` reloads the page. See *Session expiry* in [Choosing server push](../techniques/choosing-server-push.md).

**Fix proposal.** In the reconnect loop, after the `ok` check, treat a response whose Content-Type does not include `text/event-stream` like a failed one: fire `htmx:sse:error` with the status and the type, increase `connection.attempt`, and continue with backoff. That is what hx-multipart already does.

## 3. hx-sse gives only one tab a stream in Firefox

Found in the Scaffolder ([PR 127](https://github.com/svene/2026-11-29_tta-scaffolder/pull/127)), by running the generated end-to-end tests in Firefox.

**What happens.** Two tabs open the same `hx-sse:connect` URL. The first gets its stream; the request of the second waits, and it hears nothing. Chromium is not affected.

**Cause.** Firefox lets a second request for a URL wait until the answer to the first is complete, which a stream never is. `EventSource` avoids this. hx-sse uses `fetch`, for the first connection and for reconnects, and sets no `cache` mode. A `Cache-Control: no-store` in the answer does not help.

**TTA workaround.** `hx-ui-events` sets `ctx.request.cache = "no-store"` in `htmx_before_request`; hx-sse reconnects with the same request. See [One channel per tab](../techniques/server-push/htmx.md#one-channel-per-tab).

**Fix proposal.** hx-sse sets `ctx.request.cache = "no-store"` itself for `hx-sse:connect`, unless the page has set another mode.
