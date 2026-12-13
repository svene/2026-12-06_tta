package org.acme.shop.proto;

import io.quarkus.scheduler.Scheduled;
import io.quarkus.vertx.web.Route;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** PROTOTYPE #29 (throwaway): the Scaffolder's UiEventsSSE with a tick every 2 s, and counters for the check. */
@ApplicationScoped
public class UiEventsProbe {

	private final Map<HttpServerResponse, String> clients = new ConcurrentHashMap<>();
	private final AtomicInteger tick = new AtomicInteger();
	private final Map<String, AtomicInteger> counts = new ConcurrentHashMap<>();

	private void count(String k) { counts.computeIfAbsent(k, x -> new AtomicInteger()).incrementAndGet(); }

	@Route(path = "/ui-events", methods = Route.HttpMethod.GET)
	void stream(RoutingContext ctx) {
		String user = ctx.user() == null ? "-" : String.valueOf(ctx.user().principal());
		count("ui-events opened");
		System.out.println("PROTO /ui-events opened, user " + user);
		HttpServerResponse response = ctx.response();
		response.putHeader("Content-Type", "text/event-stream");
		response.putHeader("Cache-Control", "no-cache");
		response.setChunked(true);
		clients.put(response, user);
		response.closeHandler(v -> clients.remove(response));
		response.write(": open\n\n");
	}

	@Scheduled(every = "2s")
	void tick() {
		int n = tick.incrementAndGet();
		clients.keySet().forEach(r -> {
			try { r.write("event: OrderChanged\ndata: {\"id\":\"" + n + "\"}\n\n"); count("ticks sent"); }
			catch (RuntimeException e) { clients.remove(r); }
		});
	}

	/** Ends every open stream, as a proxy's idle limit or a deploy would. */
	@Route(path = "/proto/drop", methods = Route.HttpMethod.POST)
	void drop(RoutingContext ctx) {
		int n = clients.size();
		clients.keySet().forEach(HttpServerResponse::end);
		clients.clear();
		ctx.response().end("dropped " + n);
	}

	@Route(path = "/proto/stats", methods = Route.HttpMethod.GET, produces = "application/json")
	String stats() {
		StringBuilder b = new StringBuilder("{\"open\":" + clients.size());
		counts.forEach((k, v) -> b.append(",\"").append(k).append("\":").append(v.get()));
		return b.append("}").toString();
	}

	@Route(path = "/proto/count", methods = Route.HttpMethod.POST)
	void countRoute(RoutingContext ctx) { count(ctx.request().getParam("k")); ctx.response().end(); }

	@Route(path = "/fragment", methods = Route.HttpMethod.GET, produces = "text/html")
	String fragment() { count("fragment served"); return "<b>fragment " + tick.get() + "</b>"; }
}
