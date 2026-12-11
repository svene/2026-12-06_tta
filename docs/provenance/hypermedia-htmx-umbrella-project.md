# svene/2026-09-05_hypermedia-htmx-umbrella-project @ c936155

Referenced, not imported: the umbrella project stays the home of the earlier hypermedia approaches until one becomes a TTA Technique.

| Source | Destination |
|---|---|
| README (the project family, the move through template engines to Hono) | [htmx + Hono: Other hypermedia approaches](../techniques/htmx-hono/README.md#other-hypermedia-approaches) |
| docs/Variants.md (groups A and B, the project table) | [compared with server-rendered HTML: What it is](../technologies/http-json-vm/compared-with-server-html.md#what-it-is) (the four rendering approaches), summarised in [htmx + Hono: Other hypermedia approaches](../techniques/htmx-hono/README.md#other-hypermedia-approaches); the per-project detail: dropped: stays in the umbrella project |
| docs/History.md Phase 8, "Where this stands", throughlines | [htmx + Hono: How it got here](../techniques/htmx-hono/README.md#how-it-got-here) (the fork from the GraalVM demo); the earlier phases: dropped: history of approaches TTA does not cover |
| docs/Variant-Comparison.md "Architecture trade-offs", "Net", "Low lock-in", "When each model makes sense" | [HTTP with JSON view models compared with server-rendered HTML](../technologies/http-json-vm/compared-with-server-html.md) (first paint, without JavaScript, data exposure, server and build, the Hono variants' shared templates, linked for the full table); the browser-side costs were already in [htmx + Hono: Trade-offs](../techniques/htmx-hono/README.md#trade-offs) |
| docs/Variant-Comparison.md Axis 1, Axis 5, "Architecture trade-offs" (glue, extra tech, processes, footprint, failure mode, debugging, independent scaling, testing rendering), "Net", "Low lock-in", "When each model makes sense" | [Choosing a UI approach](../techniques/choosing-a-ui.md) (deployment, security, switching approach later, what the team needs, choose it when…, the quick picker); the pure-Hono variant: [Not covered yet](../techniques/choosing-a-ui.md#not-covered-yet); per-render latency: the "two hops" of First paint; where the render cost lands: dropped: it rarely decides for a system's own UI |
| docs/Variant-Comparison.md Axes 2–4, docs/Learnings.md | dropped: about the approaches TTA does not cover; linked from the umbrella project |
