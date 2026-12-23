package org.acme.shop.cross.htmlrender.infra;

import io.github.svene.tta.fanout.Fanout;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.vertx.web.Route;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The server-sent-event stream every page opens once ({@code GET /ui-events}, with the {@code hx-sse} and
 * {@code hx-ui-events} extensions), for changes the page did not ask for: another user's action, a Kafka message that
 * arrived. The audience is everyone (single-tenant, no login): {@link #broadcast} sends a UI event to every open page.
 * <p>
 * The push is a signal, never content: each message is a named event with its optional id in the data
 * ({@code event: OrderReceived}, {@code data: {"id":"4711"}}), never in the SSE {@code id:} field, which the browser
 * would send back as {@code Last-Event-ID} and which sticks to every later message. {@code hx-ui-events} fires it on
 * {@code document.body}, where components that show the changed data fetch their Component route again
 * ({@code hx-trigger="X from:body"}). A page that missed a signal catches up on {@code ChannelOpened}, which the
 * browser fires on every opening; the server replays nothing.
 * <p>
 * A comment line {@code :} goes to every open stream every {@code ui-events.heartbeat} (30 s), below the shortest idle
 * limit of an ingress (60 s at NGINX-based controllers). Envoy Gateway ends any response after its route request
 * timeout, heartbeat or not: turn it off for the route (see the README).
 * <p>
 * {@code X-Accel-Buffering: no} tells an nginx on the way not to buffer the stream. Its buffering is on by default, and
 * an nginx 1.28 then holds back everything, the headers included, so the page never sees the channel open.
 * <p>
 * Takes the name as a String, since infra cannot name the app's UiEventName.
 */
@ApplicationScoped
public class UiEventsSSE {

	private final Set<HttpServerResponse> clients = ConcurrentHashMap.newKeySet();

	@ConfigProperty(name = "ui-events.heartbeat", defaultValue = "30s")
	Duration heartbeat;

	@Inject
	Event<UiChannelOpened> opened;

	@Inject
	Fanout fanout;

	void start(@Observes StartupEvent event, Vertx vertx) {
		vertx.setPeriodic(heartbeat.toMillis(), timer -> send(":\n\n"));
		// After a gap the pages of this replica may have missed events: they catch up as if their channel had just opened.
		fanout.listen(this::sendEvent, () -> broadcastToOwnStreams("ChannelOpened", null));
	}

	@Route(path = "/ui-events", methods = Route.HttpMethod.GET)
	void stream(RoutingContext ctx) {
		HttpServerResponse response = ctx.response();
		response.putHeader("Content-Type", "text/event-stream");
		response.putHeader("Cache-Control", "no-cache");
		response.putHeader("X-Accel-Buffering", "no");
		response.setChunked(true);
		clients.add(response);
		response.closeHandler(v -> clients.remove(response));
		// A comment, so the headers are flushed and the browser sees the stream open (ChannelOpened).
		response.write(": open\n\n");
		opened.fire(new UiChannelOpened());
	}

	/** Sends the UI event to every open page of every replica, without an id. */
	public void broadcast(String eventName) {
		broadcast(eventName, null);
	}

	/**
	 * Sends the UI event to every open page of every replica; {@code id} (nullable) is the changed record, in the data.
	 * Only the fan-out gets it: each replica, this one included, writes to its own streams when the message arrives.
	 */
	public void broadcast(String eventName, String id) {
		fanout.send(message(eventName, id));
	}

	/** Only to the pages open at this replica, for what concerns the replica itself (the dev reload). */
	public void broadcastToOwnStreams(String eventName, String id) {
		sendEvent(message(eventName, id));
	}

	private static String message(String eventName, String id) {
		JsonObject message = new JsonObject().put("event", eventName);
		if (id != null) {
			message.put("id", id);
		}
		return message.encode();
	}

	private void sendEvent(String message) {
		JsonObject data = new JsonObject(message);
		Object name = data.remove("event");
		send("event: " + name + "\ndata: " + data.encode() + "\n\n");
	}

	private void send(String message) {
		clients.forEach(response -> {
			try {
				response.write(message);
			} catch (RuntimeException e) {
				clients.remove(response);
			}
		});
	}
}
