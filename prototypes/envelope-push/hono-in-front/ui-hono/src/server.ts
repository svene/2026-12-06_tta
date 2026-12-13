import {Hono, type Context} from "hono";
import type {ContentfulStatusCode, StatusCode} from "hono/utils/http-status";
import {streamSSE} from "hono/streaming";
import {serve, type ServerType} from "@hono/node-server";
import {serveStatic} from "@hono/node-server/serve-static";
import {getConnInfo} from "@hono/node-server/conninfo";
import {render, routes} from "./inbound";
import {renderEventStream} from "./event-stream";
import {defaultPage, pageList} from "./pages";
import {errorHtml, pageFragment, shell} from "./shell";

/** The dev profile's live reload: the id changes when the server restarts or the browser bundle is rebuilt. */
export type DevReload = {
	id: () => string;
	onChange: (listener: () => void) => () => void;
};

export type FrontOptions = {
	/** Quarkus, e.g. http://127.0.0.1:8080. Every request the Front server does not answer itself goes there verbatim. */
	upstream: string;
	/** The asset version: assets are served under /assets/<version>/ only. */
	version: string;
	/** The directory with css/, js/ and the bundle (js/front.js). */
	assetsDir: string;
	/** true: assets are cached for a year (a new version is a new URL). false (dev): revalidated on every load. */
	immutable: boolean;
	devReload?: DevReload;
};

/** Request headers that describe one hop, not the request: never forwarded. */
const HOP_REQUEST_HEADERS = ["host", "connection", "keep-alive", "transfer-encoding", "upgrade", "proxy-connection", "te", "forwarded"];
/** Answer headers fetch() has already acted on (it decodes the body and re-frames it): never copied. */
const HOP_ANSWER_HEADERS = ["connection", "keep-alive", "transfer-encoding", "content-encoding", "content-length", "set-cookie"];
/** An envelope is fetched afresh for the Front server: a 304 would leave nothing to render. */
const CONDITIONAL_HEADERS = ["if-none-match", "if-modified-since", "if-match", "if-unmodified-since", "if-range", "range"];

/**
 * The Front server: one Hono app, five kinds of handler, in this order.
 *
 * 1. `GET /assets/<version>/*`: htmx, Bulma and the bundle, immutable.
 * 2. `GET /uiroute/:name`: fetches the component's `{route, vm}` envelope from Quarkus and answers its HTML.
 * 3. `GET <Page URL>` (one per row of the Page table): fetches the page's routes in parallel and answers the fragment
 *    (an htmx request) or the full shell (anything else), with `Vary: HX-Request, HX-Request-Type`.
 * 4. `GET /`: a 302 to the default page, the first entry of the Page table.
 * 5. Everything else (Actions, SSE, /q/*): passed to Quarkus verbatim, method, body, status and headers.
 *
 * Quarkus decides what a user may see: a redirect, 401 or 403 from it is passed on unchanged, never rendered.
 */
export function createApp(options: FrontOptions): Hono {
	const app = new Hono();
	const upstream = options.upstream.replace(/\/$/, "");

	app.get("/assets/:version/*", async (c, next) => {
		if (c.req.param("version") !== options.version) return c.notFound();
		return serveStatic({
			root: options.assetsDir,
			rewriteRequestPath: (path) => path.slice(`/assets/${options.version}`.length),
			onFound: (_path, c) => {
				c.header("Cache-Control", options.immutable ? "public, max-age=31536000, immutable" : "no-cache");
			},
		})(c, next);
	}, (c) => c.notFound());

	app.get("/uiroute/:name", async (c) => {
		const result = await fetchHtml(c, upstream, [{name: c.req.param("name")}]);
		if (result instanceof Response) return result;
		if ("status" in result) return c.html(errorHtml(result.message), result.status as any);
		return c.html(result.join(""));
	});

	for (const page of pageList) {
		app.get(page.path, async (c) => {
			c.header("Vary", "HX-Request, HX-Request-Type");
			const result = await fetchHtml(c, upstream, page.routes);
			if (result instanceof Response) return result;
			const failed = "status" in result;
			const fragment = failed ? errorHtml(result.message) : result.join("");
			const status = (failed ? result.status : 200) as any;
			if (isFragmentRequest(c)) return c.html(pageFragment(page, fragment), status);
			return c.html(shell({version: options.version, page, pages: pageList, fragment, devReload: !!options.devReload}), status);
		});
	}

	if (defaultPage) app.get("/", (c) => c.redirect(defaultPage.path, 302));

	const devReload = options.devReload;
	if (devReload) {
		app.get("/__dev-reload", (c) => streamSSE(c, async (stream) => {
			await stream.writeSSE({data: devReload.id(), retry: 500});
			const off = devReload.onChange(() => void stream.writeSSE({data: devReload.id()}));
			await new Promise<void>((resolve) => stream.onAbort(resolve));
			off();
		}));
	}

	// PROTOTYPE (#26): a page with the push probes.
	app.get("/push-probe", (c) => c.html(`<!doctype html><html><head><meta charset="utf-8"><title>push probe</title>
<script src="/assets/${options.version}/js/htmx/4.0.2/htmx.js"></script>
<script src="/assets/${options.version}/js/htmx/4.0.2/ext/hx-sse.js"></script>
<script src="/assets/${options.version}/js/front.js"></script>
<script>window.__log = []; const t0 = performance.now();
for (const e of ["htmx:sse:open", "htmx:sse:error", "htmx:sse:after:message", "htmx:error"])
  document.addEventListener(e, ev => __log.push({e, t: Math.round(performance.now() - t0), err: String(ev.detail?.error ?? "")}));
</script></head>
<body hx-ext="front-errors, form-problems"><div id="error-banner" hidden></div>
<div id="push" hx-sse:connect="/push/reservations${new URL(c.req.url).search}" hx-swap="innerHTML"></div>
<div hx-sse:connect="/push/channel" hx-swap="none" id="channel"></div><div id="a">a</div><div id="b">b</div>
</body></html>`));

	app.all("*", async (c) => {
		const response = await upstreamFetch(`${upstream}${pathAndQuery(c)}`, {
			method: c.req.method,
			headers: forwardedHeaders(c),
			body: ["GET", "HEAD"].includes(c.req.method) ? undefined : c.req.raw.body,
		});
		if (!(response instanceof Response)) return c.html(errorHtml(response.message), response.status as any);
		// PROTOTYPE (#26): a stream of Envelopes leaves as a stream of HTML.
		if (response.ok && response.body && (response.headers.get("content-type") ?? "").includes("text/event-stream")) {
			const rendered = renderEventStream(response.body, (route, vm) => render(routes, route, vm));
			return passOn(c, new Response(rendered, {status: response.status, headers: response.headers}));
		}
		return passOn(c, response);
	});

	return app;
}

/** Starts the Front server on Node. */
export function serveFront(options: FrontOptions & {port: number; hostname?: string}): ServerType {
	const app = createApp(options);
	return serve({fetch: app.fetch, port: options.port, hostname: options.hostname});
}

/**
 * An htmx request that swaps part of the page gets the fragment. A full load, a reload, a new tab and htmx's history
 * restore (`HX-Request-Type: full`) get the shell.
 */
function isFragmentRequest(c: Context): boolean {
	return c.req.header("HX-Request") === "true" && c.req.header("HX-Request-Type") !== "full";
}

/** A failure the Front server answers with its own HTML, under this status. */
type Failure = {status: number; message: string};

/**
 * Fetches the envelopes of `pageRoutes` in parallel and renders each. Returns the HTML in order; Quarkus's own
 * redirect, 401 or 403, to pass on unchanged; or a Failure for anything else (another status, an unreachable Quarkus,
 * a render error).
 */
async function fetchHtml(c: Context, upstream: string, pageRoutes: readonly {name: string; query?: string}[]): Promise<string[] | Response | Failure> {
	const headers = forwardedHeaders(c);
	for (const name of CONDITIONAL_HEADERS) headers.delete(name);
	headers.set("Accept", "application/json");
	const responses = await Promise.all(pageRoutes.map((route) =>
		upstreamFetch(`${upstream}/uiroute/${encodeURIComponent(route.name)}${routeQuery(c, route.query)}`, {headers})));

	const failed = responses.find((r) => r instanceof Response && r.status !== 200) ?? responses.find((r) => !(r instanceof Response));
	if (failed && !(failed instanceof Response)) return failed;
	if (failed instanceof Response) {
		if (isRedirect(failed.status) || failed.status === 401 || failed.status === 403) return passOn(c, failed);
		return {status: failed.status, message: `The server answered ${failed.status}.`};
	}
	try {
		const out: string[] = [];
		for (const response of responses as Response[]) {
			const envelope = await response.json() as {route: string; vm: unknown};
			out.push(render(routes, envelope.route, envelope.vm));
		}
		return out;
	} catch (e) {
		console.error("Rendering failed", e);
		return {status: 500, message: "The page could not be rendered."};
	}
}

/** fetch() to Quarkus, redirects not followed; an unreachable Quarkus is a 502. */
async function upstreamFetch(url: string, init: RequestInit): Promise<Response | Failure> {
	try {
		return await fetch(url, {...init, redirect: "manual", duplex: "half"} as RequestInit);
	} catch (e) {
		console.error(`Upstream ${url} unreachable`, e);
		return {status: 502, message: "The application server is not reachable."};
	}
}

/**
 * The browser's request headers, minus those that describe the hop and any X-Forwarded-* the browser sent (it is not
 * trusted), plus fresh X-Forwarded-Host, -Proto and -For: Quarkus builds absolute URLs and logs from them
 * (quarkus.http.proxy.*).
 */
function forwardedHeaders(c: Context): Headers {
	const headers = new Headers(c.req.raw.headers);
	for (const name of HOP_REQUEST_HEADERS) headers.delete(name);
	for (const name of [...headers.keys()]) if (name.startsWith("x-forwarded-")) headers.delete(name);
	const url = new URL(c.req.url);
	headers.set("X-Forwarded-Host", c.req.header("host") ?? url.host);
	headers.set("X-Forwarded-Proto", url.protocol.replace(":", ""));
	const address = getConnInfo(c).remote.address;
	if (address) headers.set("X-Forwarded-For", address);
	return headers;
}

/** Quarkus's answer, unchanged but for the hop headers. Each Set-Cookie stays a header of its own. */
function passOn(c: Context, response: Response): Response {
	response.headers.forEach((value, name) => {
		if (!HOP_ANSWER_HEADERS.includes(name)) c.header(name, value, {append: true});
	});
	for (const cookie of response.headers.getSetCookie()) c.header("Set-Cookie", cookie, {append: true});
	return response.body
		? c.body(response.body, response.status as ContentfulStatusCode)
		: c.body(null, response.status as StatusCode);
}

function routeQuery(c: Context, fixed: string | undefined): string {
	const query = new URLSearchParams(new URL(c.req.url).search);
	for (const [name, value] of new URLSearchParams(fixed ?? "")) query.set(name, value);
	const s = query.toString();
	return s ? `?${s}` : "";
}

function pathAndQuery(c: Context): string {
	const url = new URL(c.req.url);
	return url.pathname + url.search;
}

function isRedirect(status: number): boolean {
	return status >= 300 && status < 400 && status !== 304;
}
