package org.acme.shop.cross.htmlrender;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An open push channel ({@code GET /ui-events}), read line by line as a browser receives it. The channel goes to
 * everyone, so events of another test's request can arrive in between: {@link #dataOf} skips to the event it asks for.
 */
public final class UiEventStream implements AutoCloseable {

	private final HttpResponse<Stream<String>> response;
	private final Thread reader;
	// The lines of messages, without the blank separators; the heartbeat comments (":") are only counted, since one can
	// arrive between any two messages.
	private final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
	private final AtomicInteger heartbeats = new AtomicInteger();

	private UiEventStream(HttpResponse<Stream<String>> response) {
		this.response = response;
		this.reader = Thread.startVirtualThread(() -> response.body().forEach(line -> {
			if (line.equals(":")) {
				heartbeats.incrementAndGet();
			} else if (!line.isEmpty()) {
				lines.add(line);
			}
		}));
	}

	/** Opens the channel and returns once the server has registered it: no later event is missed. */
	public static UiEventStream open(URI channel) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(channel).header("Accept", "text/event-stream").build();
		UiEventStream stream = new UiEventStream(HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofLines()));
		assertThat(stream.response.statusCode()).isEqualTo(200);
		assertThat(stream.next()).as("the stream is open").isEqualTo(": open");
		return stream;
	}

	/** The line after the next {@code event: <name>}. */
	public String dataOf(String event) throws InterruptedException {
		while (!next().equals("event: " + event)) {
			// another test's event, or its data
		}
		return next();
	}

	HttpResponse<Stream<String>> response() {
		return response;
	}

	AtomicInteger heartbeats() {
		return heartbeats;
	}

	/** The lines nobody has read yet. */
	BlockingQueue<String> lines() {
		return lines;
	}

	private String next() throws InterruptedException {
		String line = lines.poll(10, TimeUnit.SECONDS);
		assertThat(line).as("a line of the stream within 10 s").isNotNull();
		return line;
	}

	@Override
	public void close() {
		response.body().close();
		reader.interrupt();
	}
}
