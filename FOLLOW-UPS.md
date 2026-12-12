# Follow-ups

What is still to do, here and in the other repos that must change because of this one. Each item is a GitHub issue; an open decision becomes a wayfinder map (see [docs/agents/issue-tracker.md](docs/agents/issue-tracker.md)). This file only links them, except for the open topics still waiting for their map. Done items move to [HISTORY.md](HISTORY.md).

## Tracking issues for the ADRs

One checkbox per item of the other repos. A session working in that repo makes the change and reports its commit; the coordinating session in this repo ticks the box.

- [#3](https://github.com/svene/2026-12-06_tta/issues/3): problem details for HTTP errors ([ADR 0003](docs/adr/0003-http-errors-are-problem-details.md)).
- [#4](https://github.com/svene/2026-12-06_tta/issues/4): the OpenAPI Technique ([ADR 0004](docs/adr/0004-spec-first-openapi.md)).
- [#5](https://github.com/svene/2026-12-06_tta/issues/5): form errors as problem details ([ADR 0005](docs/adr/0005-form-errors-are-problem-details.md)).

## Other issues

- [#8](https://github.com/svene/2026-12-06_tta/issues/8): skill changes for svene/2026-11-17_ai-skills, batched: adapted once, after the Scaffolder work of several topics.
- [#9](https://github.com/svene/2026-12-06_tta/issues/9): hono-in-front, a Kubernetes example with two containers in one pod (svene/2026-11-29_tta-scaffolder).
- [#10](https://github.com/svene/2026-12-06_tta/issues/10): adapt svene/2026-07-26_quarkus-hexagon-demo-mm-per-tech to validation and problem details, once the validation topic here is stable.
- svene/2026-09-03_hypermedia-quarkus-browser-hono: its boxes in [#3](https://github.com/svene/2026-12-06_tta/issues/3) and [#5](https://github.com/svene/2026-12-06_tta/issues/5); the detail is in [a comment on #3](https://github.com/svene/2026-12-06_tta/issues/3#issuecomment-7648768437).

## Open topics in this repo

- [#11](https://github.com/svene/2026-12-06_tta/issues/11): validation, next steps (localised messages, the Technique's name, code generation for the Domain-value boilerplate); to chart as a wayfinder map when the validation work starts.
- [#12](https://github.com/svene/2026-12-06_tta/issues/12): server-rendered approaches as Techniques; parked until a project needs one.

### Waiting for a map

Each item below stays here, text unchanged, until its wayfinder map exists. The map carries the text in its Notes. Before an item leaves this file, the coordinating session checks that each of its facts is in a ticket, the Notes, "Not yet specified" or "Out of scope" of the map, and adds what is missing.

- **AsyncAPI.** The [OpenAPI Technique](docs/techniques/openapi/README.md) covers the inbound HTTP modules only. The messaging Technologies' API is their message shapes ([Receivers are the API of the system](docs/architecture/README.md#receivers-are-the-api-of-the-system)); whether they get an AsyncAPI document held to the code the same way (spec-first, a structural test of the message records, a Contract test of the consumed and produced messages) is open.
- **A slice kind for generated contracts.** The generated OpenAPI Contracts sit in a cross slice and name feature-slice records, the one exception to "a cross slice uses no feature slice" ([OpenAPI: Where it sits in TTA](docs/techniques/openapi/README.md#where-it-sits-in-tta)). A slice of its own (name open) for which that is allowed would let every `cross` slice keep the rule without exception, and an architecture test could check it. It keeps the package cycle (the Receiver implements the Contract, which names the Receiver's records). One generator run per feature, into the feature slice, removes the cycle too, at the cost of a Maven execution per feature. Neither is checked today.
- **Navigation with browser rendering** (low priority, a possible future addition to htmx-hono). For now Page URLs are one more advantage of hono-in-front, and htmx-hono's menu swaps `#app` without changing the URL. A pushed Component route URL answers an envelope, so back/forward (htmx 4 re-requests the URL and swaps the `body`), reload and bookmarks break ([compared with server-rendered HTML: Navigation](docs/technologies/http-json-vm/compared-with-server-html.md#navigation)). Likely fix: page URLs the shell answers, mapped to their Component route, and `hx-push-url` with the page URL; test which URL htmx re-fetches when the two differ. Put off until after #4's item for OpenAPI with a view-model UI; the fix then adds the page URLs to the view-model spec. The htmx-hono skill's `references/add-page.md` pushes the route URL (`hx-push-url="true"`); drop it now (the batched ai-skills work), and adopt the fix once settled. hono-in-front solves it for itself (Page URLs answer full pages).
- **Version skew with browser rendering.** After a deploy an open page's old bundle renders the new server's envelopes, and the bundle's path names no version ([Version skew](docs/technologies/http-json-vm/compared-with-server-html.md#version-skew)). Likely fix: a versioned bundle path, and a version on each envelope that the extension compares, reloading the page on a mismatch. hono-in-front avoids it by deploying both together.
- **Server push.** [Choosing how the server pushes to the browser](docs/techniques/choosing-server-push.md) compares the options without settling on one; its "Still to find out" lists what prototypes must answer first. Whatever is chosen, the Scaffolder's SSE today has gaps: no heartbeat (an Ingress cuts it after 60 s of silence), no catch-up on reconnect, `hx-sync` left at its default, and a Kafka group id that delivers each `OrderReceived` to one replica only. Fix them once the guide's open points are settled, not before. A demo project for the streaming topic (a new repo, someday) is planned: it would try out the options side by side (hx-sse, hx-multipart, hx-streaming, perhaps hx-ws) against Quarkus, through the Front server and an Ingress, and answer the guide's "Still to find out".
