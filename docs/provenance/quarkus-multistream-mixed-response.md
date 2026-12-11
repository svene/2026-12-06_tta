# svene/2026-08-02_quarkus-multistream-mixed-response @ 6c38826

Referenced, not imported: a demo of a streamed `multipart/mixed` answer in Quarkus, swapped part by part by htmx 4's `hx-multipart`.

| Source | Destination |
|---|---|
| `MultipartMixedResource` (a `Multi<byte[]>` of Qute-rendered parts with hand-written boundaries), the htmx 4 page with `hx-multipart` | [Choosing how the server pushes to the browser](../techniques/choosing-server-push.md): the streamed multipart column and "SSE or streamed multipart with content" |
| `MultipartMixedResourceStreamingTest` (no `Content-Length`, boundaries arrive spaced) | the same page, the Testing row |
| Qute templates, tick interval and part count, the vendored htmx 4.0.0-beta6 | dropped: demo detail; the guide's facts are checked against htmx 4.0.2 |
