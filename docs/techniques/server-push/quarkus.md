# Server push with Quarkus

How the [Server push Technique](README.md) is realised with Quarkus and Maven, for the delivery SSE. The Scaffolder generates this for every UI once [svene/2026-11-29_tta-scaffolder#29](https://github.com/svene/2026-11-29_tta-scaffolder/issues/29) is done. Until then its Kafka projects have the older setup described in [Where TTA stands today](../choosing-server-push.md#where-tta-stands-today): a bare event name in `data:`, no heartbeat, no catch-up, and one Kafka group for all replicas. The code below comes from the prototypes listed under [Sources](#sources).

## Where the files are

All of it lives in the UI's inbound Technology module (`inbound-http-json-vm` with htmx + Hono or Hono in front):

| Path (under `src/main/java/<pkg>/`) | Holds |
|---|---|
| `cross/htmlrender/infra/UiEventsSSE.java` | the channel `GET /ui-events`: the open streams, `broadcast`, the heartbeat, ending streams within the session timeout |
| `cross/htmlrender/app/UiEventName.java` | the UI event names, with `ChannelOpened` and, in dev, `DevReload` |
| `feature/<x>/<X>EventReceiver.java` | observes the core's CDI events and broadcasts UI events |
| `cross/security/LoginChallengeFilter.java` | with a login: `401` + `HX-Refresh` for htmx requests |

The browser side, `js/hx-ui-events.js`, is on [Server push with htmx](htmx.md).

## The channel

`UiEventsSSE` is a Vert.x route, so it holds streams without a worker thread:

```java
@ApplicationScoped
public class UiEventsSSE {
    private final Set<HttpServerResponse> streams = ConcurrentHashMap.newKeySet();

    @Route(path = "/ui-events", methods = Route.HttpMethod.GET)
    void open(RoutingContext rc) {
        HttpServerResponse res = rc.response()
            .putHeader("Content-Type", "text/event-stream")
            .putHeader("Cache-Control", "no-cache")
            .setChunked(true);
        res.write(": open\n\n");          // flushes the headers, so the browser sees the stream open
        streams.add(res);
        res.closeHandler(v -> streams.remove(res));
    }

    public void broadcast(UiEventName name, String id) {
        String data = id == null ? "{}" : "{\"id\":\"" + id + "\"}";
        String msg = "event: " + name.name() + "\ndata: " + data + "\n\n";
        streams.forEach(s -> s.write(msg));
    }
}
```

- **A named event, the id in `data`.** Each message is `event: <name>` with `data: {"id":"17"}`, or `data: {}` without an id. It never writes `id:`, which the browser would send back as `Last-Event-ID` and which sticks to every later message. Use a JSON library for the data when ids are not plain.
- **No replay.** The page catches up by fetching on `ChannelOpened`, which the browser fires itself; the server sends nothing on open but the comment line.
- **A `Multi` works too.** A RESTEasy Reactive method `@GET @Produces(SERVER_SENT_EVENTS)` returning `Multi<OutboundSseEvent>` gives the same wire; the Vert.x route keeps the set of streams and the heartbeat in one place.

## The heartbeat

A periodic timer writes an SSE comment to every open stream:

```java
@ConfigProperty(name = "ui-events.heartbeat", defaultValue = "30s") Duration heartbeat;

void start(@Observes StartupEvent e, Vertx vertx) {
    vertx.setPeriodic(heartbeat.toMillis(), t -> streams.forEach(s -> s.write(":\n\n")));
}
```

30 s stays below the shortest idle limit, 60 s at NGINX-based Ingress controllers. Traefik has none; Node's `fetch` in a Front server gives up after 300 s without data; Quarkus's own `quarkus.http.idle-timeout` is 30 min. With Envoy Gateway, turn the route's request timeout off, which a heartbeat cannot fix: `HTTPRoute` `timeouts.request: 0s`, or `requestTimeout` in a `BackendTrafficPolicy` ([Keep-alive and proxies](../choosing-server-push.md#keep-alive-and-proxies)).

## Session expiry

With form login (`quarkus.http.auth.form.*`):

- **Ending streams.** The route remembers when each stream opened and ends it (`res.end()`) after at most `quarkus.http.auth.form.timeout`. The browser reconnects, and the reconnect passes the authentication check like any request. Note `new-cookie-interval`: the session's cookie is renewed only by requests, never by an open stream.
- **`401` for htmx requests.** A route filter turns the login redirect into `401` with `HX-Refresh: true` for a request with `HX-Request: true`; a browser navigation keeps the `302`:

  ```java
  @RouteFilter(1000)
  void challenge(RoutingContext rc) {
      if ("true".equals(rc.request().getHeader("HX-Request"))) {
          rc.addHeadersEndHandler(v -> {
              HttpServerResponse res = rc.response();
              String loc = res.headers().get("Location");
              if (res.getStatusCode() == 302 && loc != null && loc.endsWith("/login.html")) {
                  res.setStatusCode(401);
                  res.headers().remove("Location");
                  res.putHeader("HX-Refresh", "true");
              }
          });
      }
      rc.next();
  }
  ```

  hx-sse sends `HX-Request: true` on its reconnect too, so the channel gets the `401` and the page reloads into the login ([Session expiry](../choosing-server-push.md#session-expiry)). With OIDC this is untested.
- **Logout and role changes** close the user's streams, so the next opening checks membership again ([Audience](README.md#audience)).

## From the Handler to the channel

The Handler fires a plain CDI event; an EventReceiver in the inbound module observes it:

```java
// core: feature/reservation/ReservationHandler.java
@Inject Event<ReservationConfirmed> confirmed;
...
store.confirm(id);
confirmed.fire(new ReservationConfirmed(id));

// inbound-http-json-vm: feature/reservation/ReservationEventReceiver.java
@ApplicationScoped
class ReservationEventReceiver {
    @Inject UiEventsSSE uiEvents;

    void on(@Observes ReservationConfirmed e) {
        uiEvents.broadcast(UiEventName.ReservationConfirmed, e.id().toString());
    }
}
```

The Scaffolder's Kafka slice has the same shape today: `OrderHandler` fires `OrderReceived`, and `OrderEventReceiver` observes it and broadcasts `OrderReceived` ([Kafka with Quarkus: With htmx-hono](../../technologies/kafka/quarkus.md#with-htmx-hono)).

**Background work.** An Action that starts long work stores it as pending, starts the work and answers at once. The work runs on a virtual thread ([Virtual threads](../virtual-threads/README.md)), and it stores the result before it fires the event. An Action that also pushes, for other tabs, answers `HX-Trigger` with the same UI event as it broadcasts.

## Fan-out across replicas

Every replica must receive every message that leads to a UI event, and broadcast it to its own streams. With Kafka, give each replica its own consumer group for that channel, starting at the end of the topic:

```properties
mp.messaging.incoming.orders-ui-in.topic=orders
mp.messaging.incoming.orders-ui-in.group.id=${quarkus.uuid}
mp.messaging.incoming.orders-ui-in.auto.offset.reset=latest
```

A replica that starts misses nothing that matters: its pages catch up on `ChannelOpened`. Where processing the message changes state, keep that consumer (the Scaffolder's `orders-in`) on the shared group, so one replica processes each message, and read the topic a second time on a group per replica only to broadcast. Redis pub/sub is the alternative without Kafka ([Fan-out across replicas](../choosing-server-push.md#fan-out-across-replicas)).

## Dev mode

- **HTTP/1.1.** Dev mode stays on HTTP/1.1: HTTP/2 in the browser needs TLS on Quarkus and, with Hono in front, on the Front server, and Playwright would have to accept the certificates. Six connections per host across all tabs is enough for development.
- **Dev reload on the channel.** Dev reload becomes the UI event `DevReload` on `/ui-events`, with the bundle's build id in its data. With htmx + Hono, `JsBundleWatcher` broadcasts it on `UiEventsSSE`, and `DevReloadSSE` and `js/dev-reload.js` go away. With Hono in front, the Front server adds it, in dev only, to the stream it passes through, and its `/__dev-reload` goes away. Production is unchanged.

## Testing

- **The channel**: a `@QuarkusTest` opens `GET /ui-events` with a Vert.x or JDK HTTP client, asserts `text/event-stream`, fires the CDI event and reads `event: ReservationConfirmed` with `data: {"id":"…"}`. With `ui-events.heartbeat=1s` in the test profile, it reads a `:` line.
- **The Handler**: stores pending, then confirmed, and fires the event; no channel.
- **Session expiry**: with a short `quarkus.http.auth.form.timeout`, an htmx request after expiry gets `401` and `HX-Refresh: true`, a navigation the `302`, and an open stream ends.
- **End to end**: Playwright, see [Server push with htmx](htmx.md#testing).

## Sources

- The prototypes on htmx 4.0.2 and Quarkus 3.40.2, listed in [Server push: Sources](README.md#sources); the route filter and the stream on [prototype/session-expiry](https://github.com/svene/2026-12-06_tta/tree/prototype/session-expiry/prototypes/session-expiry) @ bbd3053, the named event with its id on [prototype/sse-event-id](https://github.com/svene/2026-12-06_tta/tree/prototype/sse-event-id/prototypes/sse-event-id) @ 7c22e78.
- The Scaffolder's `UiEventsSSE` and `OrderEventReceiver` (golden project kafka + htmx-hono, main at 5b1f506).
- Quarkus guides: Reactive Routes (`@Route`, `@RouteFilter`), Security form authentication (`quarkus.http.auth.form.timeout`, `new-cookie-interval`), Kafka ("Using unique consumer groups").
