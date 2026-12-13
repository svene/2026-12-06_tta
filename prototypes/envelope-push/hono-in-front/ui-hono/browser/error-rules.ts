declare const htmx: any;

/**
 * Registers the `front-errors` htmx 4 extension: what the browser does with an answer that is not a fragment to swap.
 * The Front server renders every fragment, so this is all that is left of the htmx + Hono extension.
 *
 * - 401: neither swapped nor pushed; the browser loads the requested URL as a full page (a GET of a Page URL), else
 *   reloads the current page, so the server's answer to an unauthenticated full page (a login redirect, say) applies.
 * - 403: neither swapped nor pushed; the error banner says so.
 * - Problem details of a form (invalid input, a Business rule): neither swapped nor pushed; form-problems shows them.
 * - Any other 4xx or 5xx: neither swapped nor pushed; the error banner shows a generic text.
 *
 * Gotchas:
 * - htmx 4 extensions are global: these hooks run for every request, whatever `hx-ext` says.
 * - htmx 4 updates the history even when the swap is "none" (noSwap). So a failed navigation clears the push and
 *   replace of the request, or its URL would be pushed with the old content.
 * - Never `return false` from a hook: htmx would skip the other extensions' hooks (form-problems' among them).
 */
export function registerErrorRules(): void {
	htmx.registerExtension("front-errors", {
		init: () => {
			htmx.config.noSwap = [...htmx.config.noSwap, "4xx", "5xx"];
		},

		htmx_after_request: (elt: Element, detail: any) => {
			const ctx = detail.ctx;
			const status: number = ctx.response?.status ?? 0;
			if (status < 400) {
				succeeded(elt);
				return;
			}
			noSwapNoPush(ctx);
			if (status === 401) {
				loadAsFullPage(ctx);
				return;
			}
			if (status === 403) {
				failed(elt, "You are not allowed to do this.");
				return;
			}
			if (status >= 500) {
				failed(elt, `Server error (${status}). Please try again.`);
				return;
			}
			const contentType: string = ctx.response?.headers?.get?.("content-type") ?? "";
			// A form's problem details are its Action's answer: form-problems shows them, the form did not fail.
			if (contentType.includes("application/problem+json") && elt instanceof HTMLFormElement) {
				succeeded(elt);
				return;
			}
			failed(elt, `Request failed (${status}). Please try again.`);
		},

		// The server is unreachable, or a hook threw.
		htmx_error: (elt: Element) => {
			failed(elt, "Something went wrong. Please try again.");
		},
	});
}

/** Stops the swap and the history update: "false" rather than null, which a boosted element would turn into a push. */
function noSwapNoPush(ctx: any): void {
	ctx.swap = "none";
	ctx.push = "false";
	ctx.replace = "false";
	if (ctx.hx) {
		ctx.hx.pushurl = null;
		ctx.hx.replaceurl = null;
	}
}

/**
 * A GET of a Page URL loads that URL as a full page; anything else (a component's /uiroute/ URL, which is no page, or
 * an Action) reloads the current page.
 */
function loadAsFullPage(ctx: any): void {
	const method = String(ctx.request?.method ?? "GET").toUpperCase();
	const url = new URL(String(ctx.request?.action ?? location.href), location.href);
	if (method === "GET" && url.origin === location.origin && !url.pathname.startsWith("/uiroute/")) {
		location.assign(url.href);
	} else {
		location.reload();
	}
}

/*
 * `#error-banner` (the shell) is shown while the last request of some element still in the page failed. Tracked per
 * element, not per request: one event can start several requests, in any order, and one succeeding must not hide
 * another's failure. An element swapped out no longer counts.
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
