# Prototype: LISTEN/NOTIFY as the fan-out across replicas (#101)

Throwaway. The first commit is a project as Scaffolder 1.16.1 generates it (htmx + Hono, Playwright); the second moves its state to Postgres and adds the fan-out. Quarkus 3.40.2.1, Java 25, Postgres 18, 2026-12-23.

## What to read

The two fan-out modules were local here. Since 0.6.0 they are Shared libraries in [tta-libs](https://github.com/svene/2026-12-18_tta-libs#fan-out-across-replicas-tta-fanout-tta-fanout-postgres), and this project uses those; the findings below were made with the local ones, which are in this branch's history.

- `tta-fanout`: `Fanout` (send, receive, report a gap) and `LocalFanout`, the in-process default (`@DefaultBean`).
- `tta-fanout-postgres`: `PostgresFanout`, about 100 lines of code: `pg_notify` on a pooled connection, `LISTEN` on one connection of its own on a virtual thread. Only `app-server` depends on it, with runtime scope.
- `inbound-http-json-vm`: `UiEventsSSE.broadcast` hands the message to the fan-out. Handlers, EventReceivers, Actions and templates did not change for it.
- `outbound-postgres`: plain JDBC, only there so the replicas share their state. The core's unit tests, written for the in-memory Handlers, are deleted.

## Run

```sh
./mvnw verify                      # with the Postgres fan-out (needs Docker)
./mvnw verify -Dsingle-replica     # without it: the in-process default
./mvnw package -DskipTests && cd e2e-playwright && npm ci && node replicas.mjs   # the checks below
E2E_SERVER=dev npx playwright test # the generated suite
```

## Results

- Both builds: 135 tests pass, the architecture tests included. The dependency tree of `inbound-http-json-vm` has no Postgres, JDBC or Agroal. The generated Playwright suite passes in dev mode.
- An order placed on A shows on B's page about 25 ms later; every page gets the event once.
- Listen connections killed, an order placed, connections back: the pages end on the newest state, through a `ChannelOpened` the server sends on the open streams. It works as a UI event, no change in the browser.
- A listen connection that falls silent without a close or reset: noticed after 15 s (probe after 10 s of silence, 5 s for the answer).
- `pg_notify` refused: the request answers 204, the sending replica's pages get the event, the other replica's do not, until the next event.
- Postgres stopped and started: pages without database access answer, the pages end on the newest state, two settings provided (below).
- A third replica started, killed, started, stopped and started under about 100 orders/s: no order failed, every page ends on all orders.

## Found on the way

1. **The catch-up fetch can meet a dead pooled connection.** After Postgres restarted, `ChannelOpened` went out, the fetches got a `500` from connections that had died in the pool, and the pages stayed stale. `quarkus.datasource.jdbc.validate-on-borrow=true` fixes it; with only that setting switched off the check fails again.
2. **Quarkus takes the replica out of service by itself.** With `quarkus-smallrye-health`, the datasource's own readiness check answers `503` while Postgres is down. `quarkus.datasource.health-exclude=true` stops that.
3. **While a replica cannot listen, its own pages get nothing either**, not even for its own actions, as long as sending works: `broadcast` goes through the fan-out only. The page that acted still has its `HX-Trigger`.
4. **`DevReload` must not go through the fan-out.** It names one replica's build. Two dev servers on one database would send each other's build id and reload their pages forever (from the code, not tried). It also fires on the event loop, where a blocking send is not allowed. `UiEventsSSE.broadcastToOwnStreams` sends it, and the `ChannelOpened` after a gap.
5. **A channel belongs to its database**, so applications sharing a database need different channel names.
6. `@ConfigProperty(defaultValue = "${…}")` does not expand the expression; the default for `listen-url` sits in the module's `META-INF/microprofile-config.properties`.

pgjdbc is enough: the reconnect loop is small and finds a dead connection, so the Vert.x `PgSubscriber` and its second driver were not tried. Not tried either: PgBouncer, failover to a standby, a native image, the limit of the notify lock at higher write rates.
