# Prototype #26: Envelopes pushed to htmx + Hono and to Hono in front

Throwaway. Two projects from the tta Scaffolder 0.17.0 (first commit: unchanged; second: the probe).

- Quarkus (both): `ReservationPushProbe` pushes ReservationList Envelopes as unnamed SSE messages every 500 ms
  (`/push/reservations?count=N&bad=K`, message K unrenderable), a targeted channel (`/push/channel`, Envelopes with a
  `target`), and `/push/active`, the number of open streams.
- htmx + Hono: `hx-hono.ts` renders an Envelope in `htmx_sse_before_message` (hx-sse swaps via `htmx.swap`, which
  never runs `htmx_after_request`), and keeps hx-sse's `text/event-stream` in `Accept`. Page: `/push-probe.html`.
- Hono in front: the pass-through renders a `text/event-stream` answer from Quarkus message by message
  (`ui-hono/src/event-stream.ts`). Page: `/push-probe` on the Front server.

Run: build each with `./mvnw -o package -DskipTests`; Quarkus on 8291 (htmx-hono) and 8292 (hono-in-front), the Front
server with `PORT=3292 UPSTREAM=http://127.0.0.1:8292 node ui-hono/dist/server.mjs`; then
`node check.mjs http://localhost:8291 http://localhost:3292` (Playwright). Output: check-output.txt.
