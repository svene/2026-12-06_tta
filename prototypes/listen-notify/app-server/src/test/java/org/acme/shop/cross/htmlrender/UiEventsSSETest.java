package org.acme.shop.cross.htmlrender;

import org.acme.shop.cross.htmlrender.infra.UiEventsSSE;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The push channel {@code GET /ui-events}: it answers {@code text/event-stream} and asks an nginx on the way not to
 * buffer it, a UI event reaches an open stream as a named message with its id in the data (never in the SSE
 * {@code id:} field), and a comment line, the heartbeat, goes to every open stream
 * ({@code %test.ui-events.heartbeat=1s}).
 */
@QuarkusTest
class UiEventsSSETest {

	@TestHTTPResource("/ui-events")
	URI channel;

	@Inject
	UiEventsSSE uiEvents;

	@Test
	void streams_ui_events_with_the_id_in_the_data_and_a_heartbeat() throws Exception {
		try (UiEventStream stream = UiEventStream.open(channel)) {
			assertThat(stream.response().headers().firstValue("Content-Type")).hasValueSatisfying(type -> assertThat(type).startsWith("text/event-stream"));
			assertThat(stream.response().headers().firstValue("X-Accel-Buffering")).as("nginx must not buffer the stream").hasValue("no");

			uiEvents.broadcast("OrderPlaced", "4711");
			assertThat(stream.dataOf("OrderPlaced")).as("the id is in the data").isEqualTo("data: {\"id\":\"4711\"}");

			uiEvents.broadcast("GuestsLeft");
			assertThat(stream.dataOf("GuestsLeft")).as("without an id").isEqualTo("data: {}");

			await().atMost(10, TimeUnit.SECONDS).untilAtomic(stream.heartbeats(), org.hamcrest.Matchers.greaterThanOrEqualTo(1));
			assertThat(stream.lines()).as("no SSE id: field, which would stick to every later message").noneMatch(line -> line.startsWith("id:"));
		}
	}
}
