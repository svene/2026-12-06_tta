import {render} from "./render";
import {RouteDefinition} from "./route-types";

declare const htmx: any;

/**
 * Registers the `hono` htmx 4 extension, which renders the Hono `html` templates of `routes` in the browser. Called
 * once, by the esbuild entry app/main.ts.
 *
 * `/uiroute/*` endpoints answer a JSON envelope `{route, vm}` instead of an HTML fragment. `htmx_after_request`
 * (htmx 4's place to rewrite the body before the swap) runs the template for `route` on `vm` and replaces `ctx.text`
 * with the HTML, so the normal htmx swap proceeds unchanged.
 *
 * Gotchas:
 * - htmx 4 extensions are global: these hooks run for every request, whatever `hx-ext` says. Hence the checks below.
 * - Hooks are synchronous (htmx never awaits them): every template must be in this bundle. Lazy-loaded chunks would
 *   need a `ctx.fetch` override instead.
 * - This bundle must load right after htmx.js, and neither may be `defer`red: `registerExtension` runs at parse
 *   time and must happen before htmx processes the page.
 */
export function registerHonoExtension(routes: Record<string, RouteDefinition>): void {
	htmx.registerExtension("hono", {
		init: () => {
			// A 5xx body is an error page, not a fragment: never swap it, show the banner instead.
			htmx.config.noSwap = [...htmx.config.noSwap, "5xx"];
		},

		// htmx 4 asks for text/html; the envelopes are JSON, an Action's answer problem details (the only media type
		// its Contract produces). HTML stays acceptable for error pages and redirects.
		htmx_config_request: (_elt: Element, detail: any) => {
			detail.ctx.request.headers["Accept"] = "application/json, application/problem+json, text/html;q=0.9";
		},

		htmx_after_request: (elt: Element, detail: any) => {
			const ctx = detail.ctx;
			const status: number = ctx.response?.status ?? 0;
			if (status >= 500) {
				failed(elt, `Server error (${status}). Please try again.`);
				return;
			}
			const contentType: string = ctx.response?.headers?.get?.("content-type") ?? "";
			// Problem details (a 404 or 405, say): htmx 4 swaps a 4xx, so stop it. The banner never shows `detail`.
			// A form's are its Action's answer (invalid input, a Business rule): the form-problems extension shows them
			// on the form, so the form does not count as failed. Never `return false` here: htmx would skip the other
			// extensions' hooks (form-problems' among them) and htmx:response:error. An `hx-status:4xx` attribute would
			// override `ctx.swap`, so forms must not have one (HtmxHonoConventionsTest).
			if (contentType.includes("application/problem+json")) {
				ctx.swap = "none";
				if (elt instanceof HTMLFormElement) {
					succeeded(elt);
				} else {
					failed(elt, `Request failed (${status}). Please try again.`);
				}
				return;
			}
			succeeded(elt);
			if (!ctx.text) return;
			if (!contentType.includes("application/json")) return;
			const envelope = JSON.parse(ctx.text);
			if (typeof envelope?.route !== "string") return; // JSON, but not an envelope: leave it alone
			ctx.text = render(routes, envelope.route, envelope.vm);
		},

		// The server is unreachable, or a hook threw (e.g. a template on an unexpected view model).
		htmx_error: (elt: Element) => {
			failed(elt, "Something went wrong. Please try again.");
		},
	});
}

/*
 * `#error-banner` (index.html) is shown while the last request of some element still in the page failed. Tracked per
 * element, not per request: one event can start several requests (e.g. HX-Trigger re-fetches), in any order, and one
 * succeeding must not hide another's failure. An element swapped out (e.g. re-rendered after a retry) no longer counts.
 */
const failedElements = new Set<Element>();

function failed(elt: Element, message: string): void {
	failedElements.add(elt);
	const banner = document.getElementById("error-banner");
	if (!banner) return;
	banner.textContent = message;
	banner.hidden = false;
}

function succeeded(elt: Element): void {
	failedElements.delete(elt);
	for (const e of failedElements) if (!e.isConnected) failedElements.delete(e);
	const banner = document.getElementById("error-banner");
	if (banner && failedElements.size === 0) banner.hidden = true;
}
