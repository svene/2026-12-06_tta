/**
 * PROTOTYPE (#26): renders the Envelopes in a server-sent-event stream as it passes through the Front server.
 *
 * An unnamed message whose data is an Envelope `{route, vm}` leaves as the route's HTML (one `data:` line per line of
 * HTML). Everything else (named messages, HTML, comments, id and retry) passes unchanged. A message whose template
 * throws is dropped; the stream goes on. Cancelling the result (the browser went away) cancels `upstream`.
 */
export function renderEventStream(upstream: ReadableStream<Uint8Array>, renderEnvelope: (route: string, vm: unknown) => string): ReadableStream<Uint8Array> {
	const reader = upstream.pipeThrough(new TextDecoderStream() as unknown as ReadableWritablePair<string, Uint8Array>).getReader();
	const encoder = new TextEncoder();
	let buffer = "";
	return new ReadableStream<Uint8Array>({
		async pull(controller) {
			for (;;) {
				const end = buffer.search(/\r\n\r\n|\n\n|\r\r/);
				if (end >= 0) {
					const sep = buffer.slice(end).match(/^(\r\n\r\n|\n\n|\r\r)/)![0];
					const block = buffer.slice(0, end);
					buffer = buffer.slice(end + sep.length);
					const out = renderBlock(block, renderEnvelope);
					if (out !== null) {
						controller.enqueue(encoder.encode(out + "\n\n"));
						return;
					}
					continue;
				}
				const {value, done} = await reader.read();
				if (done) {
					controller.close();
					return;
				}
				buffer += value;
			}
		},
		cancel(reason) {
			return reader.cancel(reason);
		},
	});
}

/** One message block; null drops it. */
function renderBlock(block: string, renderEnvelope: (route: string, vm: unknown) => string): string | null {
	const lines = block.split(/\r\n|\n|\r/);
	const data: string[] = [];
	let named = false;
	for (const line of lines) {
		const field = line.split(":", 1)[0];
		if (field === "data") data.push(line.slice(5).replace(/^ /, ""));
		if (field === "event") named = true;
	}
	if (named || data.length === 0) return block;
	let envelope: any;
	try {
		envelope = JSON.parse(data.join("\n"));
	} catch {
		return block;
	}
	if (typeof envelope?.route !== "string") return block;
	let rendered: string;
	try {
		rendered = renderEnvelope(envelope.route, envelope.vm);
		// A channel Envelope names its target: a partial, so one stream can feed several components.
		if (typeof envelope.target === "string") {
			rendered = `<hx-partial hx-target="#${cssEscape(envelope.target)}" hx-swap="innerHTML">${rendered}</hx-partial>`;
		}
	} catch (e) {
		console.error("Envelope render failed", e);
		return null;
	}
	const kept = lines.filter((line) => line.split(":", 1)[0] !== "data");
	return [...kept, ...rendered.split(/\r\n|\n|\r/).map((l) => `data: ${l}`)].join("\n");
}

function cssEscape(id: string): string {
	return id.replace(/[^a-zA-Z0-9_-]/g, (ch) => `\\${ch.codePointAt(0)!.toString(16)} `);
}
