declare const htmx: any;

/**
 * Registers the `ui-events` htmx 4 extension, for the element that opens the push channel
 * (`<div hx-sse:connect="/ui-events" hx-ui-events></div>`, outside every swap target; `hx-sse` does the connecting).
 * Server push is a signal, never content: each named SSE message is a UI event.
 *
 * - It fires the event on `document.body`, with the parsed data as `detail` (`event: OrderReceived`,
 *   `data: {"id":"4711"}`), where components listen with `hx-trigger="OrderReceived from:body"`, just as for an
 *   `HX-Trigger` response header, and filter with `OrderReceived[detail.id==='4711'] from:body`. hx-sse's own
 *   dispatch (on the channel element, with the SSE `id:` field) is cancelled.
 * - It fires `ChannelOpened` on `document.body` each time the channel opens, the first time included: components that
 *   list it in their trigger catch up on what they missed while it was down.
 * - The first connect is retried until the channel opens (hx-sse reconnects only a stream that has been open once),
 *   with the delays of hx-sse: the retries happen inside the one pending htmx request, so there is never a second
 *   stream, and htmx shows no error banner for it.
 * - `DevReload` (sent in development only) carries the build id: the page reloads when it differs from the one it
 *   first saw. Production never sends it.
 *
 * Gotcha: load it after htmx.js and ext/hx-sse.js, neither deferred, like every extension.
 */
export function registerUiEventsExtension(): void {
	let api: any;
	let buildId: string | undefined;
	const on = (elt: Element | null) => !!elt && api.attributeValue(elt, "hx-ui-events") != null;

	htmx.registerExtension("ui-events", {
		init: (internalAPI: any) => {
			api = internalAPI;
		},

		htmx_sse_before_message: (elt: Element, detail: any) => {
			if (!on(elt)) return;
			const message = detail.message;
			if (!message.event) return; // unnamed messages swap content: leave them to hx-sse
			let data: unknown = {};
			try {
				data = message.data ? JSON.parse(message.data) : {};
			} catch {
				// a bare name: no id
			}
			if (typeof data !== "object" || data === null || Array.isArray(data)) data = {};
			if (message.event === "DevReload") {
				const id = (data as {id?: unknown}).id;
				if (buildId !== undefined && id !== buildId) location.reload();
				buildId ??= typeof id === "string" ? id : undefined;
			}
			htmx.trigger(document.body, message.event, data);
			return false; // hx-sse skips its own dispatch
		},

		htmx_before_request: (elt: Element, {ctx}: any) => {
			if (!on(elt)) return;
			if (api.htmxProp(elt).sse) return false; // open, or hx-sse is reconnecting it: never a second stream
			clearTimeout(ctx.requestTimeout); // it would end the retries; connect() times each attempt instead
			ctx.fetch = (url: string, request: RequestInit) => connect(elt, url, request);
		},

		htmx_sse_after_connection: (elt: Element) => {
			if (on(elt)) htmx.trigger(document.body, "ChannelOpened", {});
		},
	});
}

/**
 * Fetches the channel until it answers with an event stream. hx-sse reconnects only a stream that has been open once,
 * so the first connect is retried here, with the delays of hx-sse: 500 ms, doubled up to 60 s, with 30 % jitter.
 */
async function connect(elt: Element, url: string, request: RequestInit): Promise<Response> {
	const given = request.signal!;
	for (let delay = 500; ; delay = Math.min(delay * 2, 60_000)) {
		const attempt = new AbortController();
		const abort = () => attempt.abort();
		given.addEventListener("abort", abort); // kept on success: aborting the request still ends the stream
		const timeout = setTimeout(abort, htmx.config.defaultTimeout);
		try {
			const response = await fetch(url, {...request, signal: attempt.signal});
			if (response.ok && response.headers.get("content-type")?.includes("text/event-stream")) return response;
		} catch {
			// network error or timeout: try again
		} finally {
			clearTimeout(timeout);
		}
		given.removeEventListener("abort", abort);
		attempt.abort(); // frees the connection of an answer nobody reads
		await new Promise((resolve) => setTimeout(resolve, delay * (0.7 + Math.random() * 0.6)));
		if (given.aborted || !elt.isConnected) throw new DOMException("The channel element is gone", "AbortError");
	}
}
