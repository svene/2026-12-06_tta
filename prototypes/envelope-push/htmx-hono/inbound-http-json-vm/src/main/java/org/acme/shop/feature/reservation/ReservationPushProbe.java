package org.acme.shop.feature.reservation;

import io.smallrye.mutiny.Multi;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.acme.shop.cross.htmlrender.app.UiRouteName;
import org.acme.shop.cross.htmlrender.infra.UiResponse;
import org.jboss.resteasy.reactive.RestStreamElementType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * PROTOTYPE (#26): pushes a ReservationList Envelope every 500 ms, one more item each time, as unnamed SSE messages.
 * {@code ?bad=N}: message N carries a view model the template cannot render. {@code /push/active} counts open streams.
 */
@Path("/push")
public class ReservationPushProbe {

	static final AtomicInteger ACTIVE = new AtomicInteger();

	@GET
	@Path("/reservations")
	@Produces(MediaType.SERVER_SENT_EVENTS)
	@RestStreamElementType(MediaType.APPLICATION_JSON)
	public Multi<UiResponse> reservations(@QueryParam("bad") int bad, @QueryParam("count") Integer count) {
		int n = count == null ? 6 : count;
		return Multi.createFrom().ticks().every(Duration.ofMillis(500)).select().first(n)
			.map(tick -> {
				int i = tick.intValue() + 1;
				if (i == bad) return new UiResponse(UiRouteName.ReservationList, Map.of("nope", true));
				List<ReservationListItemVM> items = new ArrayList<>();
				for (int k = 1; k <= i; k++) items.add(new ReservationListItemVM("Guest " + k + " <b>&" + (k == i ? " @" + System.currentTimeMillis() : ""), k));
				return new UiResponse(UiRouteName.ReservationList, new ReservationListVM(items));
			})
			.onSubscription().invoke(() -> ACTIVE.incrementAndGet())
			.onTermination().invoke(() -> ACTIVE.decrementAndGet());
	}

	/** A channel Envelope: like UiResponse, plus the id of the element it replaces. */
	public record TargetedEnvelope(UiRouteName route, Object vm, String target) {}

	/** {@code /push/channel}: one stream for two components; Envelopes alternate between #a and #b. */
	@GET
	@Path("/channel")
	@Produces(MediaType.SERVER_SENT_EVENTS)
	@RestStreamElementType(MediaType.APPLICATION_JSON)
	public Multi<TargetedEnvelope> channel() {
		return Multi.createFrom().ticks().every(Duration.ofMillis(300)).select().first(6)
			.map(tick -> {
				int i = tick.intValue() + 1;
				String target = i % 2 == 1 ? "a" : "b";
				return new TargetedEnvelope(UiRouteName.ReservationList,
					new ReservationListVM(List.of(new ReservationListItemVM(target + " #" + i, i))), target);
			});
	}

	@GET
	@Path("/active")
	@Produces(MediaType.TEXT_PLAIN)
	public int active() {
		return ACTIVE.get();
	}
}
