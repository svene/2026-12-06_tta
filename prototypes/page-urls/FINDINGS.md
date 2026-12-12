# Findings: Page URLs with htmx 4 (issue #19)

Versions: htmx 4.0.2 (vendored by the Scaffolder), Quarkus 3.40.1.2, Java 25, Hono 5.0.1, Playwright 1.65.1,
Scaffolder main 3fdafb2. Raw logs are in `out/`.

## 1. `hx-boost="true"` on `<nav>` does not boost in htmx 4

Inheritance is explicit in htmx 4, and `hx-boost` is read without implicit inheritance. With `hx-boost="true"` on
`<nav>` every Menu click is a plain document load, in both UIs. Observed: the document load counter goes up on each click,
and no `HX-*` request is sent. The design still works, but only as plain links.

The smallest working set is **`hx-boost:inherited="true"` on `<nav>`** and plain `<a href="<Page URL>">` links. No
`hx-target` and no `hx-select` are needed.

## 2. htmx-hono: the shell answers every Page URL, and `#app` fills from `location.pathname`

Setup: Quarkus answers `/restaurant` and `/frontend-demo` with the shell `index.html`. `/` answers 302 to `/restaurant`.
The bundle registers an extension whose `htmx_before_process` hook fills an empty `#app` from a Page table keyed by
`location.pathname`, with `<div hx-get="/uiroute/<Route>" hx-trigger="load">`.

A boosted Menu click, `fetch GET /frontend-demo`, sends:
`HX-Request: true`, `HX-Boosted: true`, `HX-Request-Type: full`, `HX-Target: body`.

- The response is the shell. htmx removes `<head>` but takes its `<title>`, then swaps `body` with `innerHTML`.
- **The push happens before the swap.** The events come in this order: `before:swap` (still at the old path), then
  `after:history:push` (new path), then `after:swap`. So `location.pathname` is already the new Page URL when the swapped
  body is processed. The Page table fill saw `/restaurant`, then `/frontend-demo`, and `GET /uiroute/FrontendDemoPage`
  followed.
- htmx and the bundle did not run again: the head-script counter and the bundle counter stayed at 1. The inline
  scripts in `<body>` do run again on each boosted swap.
- The only console error is a 404 for `/dev-reload` on each document load. It comes from the prod jar and is unrelated.

**Back and forward** send `fetch GET /frontend-demo` with `HX-Request-Type: full` and
`HX-History-Restore-Request: true`. They send **no `HX-Request` and no `HX-Boosted`**.
- htmx swaps `body` with `outerSync`, and `#app` fills from the right path.
- This also works when going back to an entry that was first loaded as a document, because htmx stamps that entry with
  `replaceState`.

**Reload and direct load** of `/frontend-demo` are plain document loads and are correct. `/` redirects to `/restaurant`.

**After boosted navigation, the Action works.** `POST /reservations` goes out, then ReservationForm and ReservationList
are re-fetched, and the list shows "Proto19: table for 2".

**Without boost** (`none`, and in effect `plain`), every case is a plain page load and all of them are correct.

Side effect: the title is now always the shell's title. Before, it came from the page fragments under `pages/`, which
are gone. If the title should follow the page, the Page table can carry it and the fill can set `document.title`.

## 3. Hono in front: the Front server needs no change

Change: the Menu becomes `<a class="navbar-item" href="${page.path}">`, and `<nav>` gets `hx-boost:inherited="true"`.

A boosted Menu click sends `HX-Request: true`, `HX-Boosted: true`, `HX-Request-Type: full`, `HX-Target: body`.
- `isFragmentRequest` is false for `HX-Request-Type: full`, so the Front server answers the **full page** (shell plus
  the server-rendered page), with `Vary: HX-Request, HX-Request-Type`.
- htmx swaps `body` with `innerHTML`. It takes the title from the response (for example "Frontend demo - hif"), and the
  page renders correctly. htmx was not loaded again.
- No `HX-Boosted` check, no `hx-target` and no `hx-select` are needed. `HX-Request-Type: full` already selects the full
  page.

**History restore** (`HX-Request-Type: full`, `HX-History-Restore-Request: true`, no `HX-Request`) also gets the full
page and is swapped with `outerSync`. Back, forward, back to an entry loaded as a document, reload, direct load, and the
Action after boosted navigation are all correct. There are no console errors.

curl confirms what `/frontend-demo` answers (`out/out-hif-*-curl.txt`):

| Request headers                                     | Answer                     |
|-----------------------------------------------------|----------------------------|
| none                                                | full page                  |
| `HX-Request: true`                                  | `<title>` + fragment       |
| `HX-Request: true`, `HX-Request-Type: partial`      | `<title>` + fragment       |
| `HX-Request: true`, `HX-Boosted`, `-Type: full`     | full page                  |
| `-Type: full`, `HX-History-Restore-Request: true`   | full page                  |

So `hx-target:inherited="#app"` on `<nav>` would turn the request into a partial and get the fragment. That variant was
not run in a browser, because it is not needed.

## Surprises that affect the decided design

1. Write `hx-boost:inherited="true"`, not `hx-boost="true"`, on `<nav>`. Otherwise there is silently no boost.
2. History restore sends no `HX-Request`. A server that tells fragment from page by `HX-Request` alone would still give
   the full page here. Both servers already treat `HX-Request-Type: full` as a request for the full page.
3. Boosted swaps replace the whole `body`, so the inline scripts in `body` run again. Anything in `body` that must run
   only once should move to `<head>` or the bundle.
4. In htmx-hono the title no longer follows the page, unless the Page table carries it.
