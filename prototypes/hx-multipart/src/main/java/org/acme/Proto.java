package org.acme;

import io.smallrye.mutiny.Multi;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import org.acme.MultipartMixed.Framing;
import org.acme.MultipartMixed.Part;

import java.time.Duration;

/** PROTOTYPE (throwaway, #25). */
@Path("/")
public class Proto {

    /**
     * count HTML parts, gap ms apart. Each carries the time it was written, so the page measures the lag.
     * Part 2 is followed at once by an event-only part (OrderChanged, id 4711). heartbeat ms adds heartbeat parts.
     */
    @GET
    @Path("/stream")
    @Produces(MultipartMixed.CONTENT_TYPE)
    public Multi<byte[]> stream(@QueryParam("framing") @DefaultValue("TRAILING") Framing framing,
                                @QueryParam("count") @DefaultValue("4") int count,
                                @QueryParam("gap") @DefaultValue("1500") long gap,
                                @QueryParam("heartbeat") Long heartbeat) {
        Multi<Part> parts = Multi.createFrom().ticks().startingAfter(Duration.ofMillis(gap)).every(Duration.ofMillis(gap))
                .select().first(count)
                .onItem().transformToMultiAndConcatenate(t -> {
                    int n = (int) (long) t + 1;
                    Part html = Part.html("<div class=\"part\" data-n=\"" + n + "\" data-sent=\"" + System.currentTimeMillis()
                            + "\">" + framing + " part " + n + "</div>").with("HX-Part-ID", "" + n);
                    return n == 2
                            ? Multi.createFrom().items(html, Part.event("OrderChanged", "{\"id\":\"4711\",\"sent\":" + System.currentTimeMillis() + "}"))
                            : Multi.createFrom().item(html);
                });
        return MultipartMixed.stream(framing, parts, heartbeat == null ? null : Duration.ofMillis(heartbeat));
    }

    @GET
    @Path("/fragment")
    @Produces("text/html")
    public String fragment(@QueryParam("id") String id) {
        return "<b>order " + id + " fetched at " + System.currentTimeMillis() + "</b>";
    }
}
