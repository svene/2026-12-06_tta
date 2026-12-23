import {catalogLoaded, t, translate} from "./i18n";
import {withText} from "./problem-text";
import {render} from "./render";
import {RouteDefinition} from "./route-types";

declare const htmx: any;

/** The Bundle version of this bundle, from its file name; only readable while the script runs. */
const ownVersion = /\/hx-hono-([A-Z0-9]+)\.js/.exec((document.currentScript as HTMLScriptElement | null)?.src ?? "")?.[1];

/**
 * Registers the `hono` htmx 4 extension, which renders the Hono `html` templates of `routes` in the browser. Called
 * once, by the esbuild entry app/main.ts.
 *
 * `/uiroute/*` endpoints answer a JSON envelope `{route, vm}` instead of an HTML fragment. `htmx_after_request`
 * (htmx 4's place to rewrite the body before the swap) runs the template for `route` on `vm` and replaces `ctx.text`
 * with the HTML, so the normal htmx swap proceeds unchanged. Problem details get their texts in the User's language
 * there too (`text`, see problem-text.ts), which the form-problems extension shows.
 *
 * Gotchas:
 * - htmx 4 extensions are global: these hooks run for every request, whatever `hx-ext` says. Hence the checks below.
 * - Hooks are synchronous (htmx never awaits them): every template must be in this bundle. What a template has to wait
 *   for, the Message catalog, the `ctx.fetch` override awaits.
 * - This bundle must load right after htmx.js, and neither may be `defer`red: `registerExtension` runs at parse
 *   time and must happen before htmx processes the page.
 *
 * After a deploy a page that is still open has the old templates. Every answer names the server's Bundle version
 * (`TTA-Bundle`, BundleVersionFilter); one that differs from this bundle's is not rendered, the page is loaded again.
 */
export function registerHonoExtension(routes: Record<string, RouteDefinition>): void {
	htmx.registerExtension("hono", {
		init: () => {
			// A 5xx body is an error page, not a fragment: never swap it, show the banner instead.
			htmx.config.noSwap = [...htmx.config.noSwap, "5xx"];
		},

		// htmx 4 asks for text/html; the envelopes are JSON. HTML stays acceptable for error pages and redirects.
		htmx_config_request: (_elt: Element, detail: any) => {
			// The push channel's connect (hx-sse) asks for text/event-stream, and an endpoint that checks it answers 406
			// to anything else: keep it.
			const headers = detail.ctx.request.headers;
			const stream = /text\/event-stream/.test(headers["Accept"] ?? headers["accept"] ?? "") ? ", text/event-stream" : "";
			headers["Accept"] = "application/json, text/html;q=0.9" + stream;
			// No answer is rendered before its texts are there.
			const fetchAnswer = detail.ctx.fetch ?? window.fetch.bind(window);
			detail.ctx.fetch = async (...request: Parameters<typeof fetch>) => {
				const [answer] = await Promise.all([fetchAnswer(...request), catalogLoaded]);
				return answer;
			};
		},

		// Runs before anything reads the answer, so an old template never meets a new view model. An answer without the
		// header (a proxy's error page, say) is no mismatch.
		htmx_before_response: (_elt: Element, detail: any) => {
			const ctx = detail.ctx;
			const serverVersion: string | null = ctx.response.headers.get("TTA-Bundle");
			if (!ownVersion || !serverVersion || serverVersion === ownVersion) return;
			delete ctx.hx.trigger; // htmx would still fire it, and the components would re-fetch
			loadNewVersion(serverVersion, navigationOf(ctx.hx));
			return false;
		},

		htmx_after_request: (elt: Element, detail: any) => {
			const ctx = detail.ctx;
			const status: number = ctx.response?.status ?? 0;
			// A page that did not load: htmx 4 would swap a 4xx into the body, Menu and all, and pushes the URL even when it
			// swaps nothing. Keep the page and its URL.
			if (status >= 400 && ctx.target === document.body) {
				ctx.swap = "none";
				ctx.push = "false"; // not null: a boosted link would turn that into a push
				ctx.replace = "false";
			}
			if (status >= 500) {
				failed(elt, withStatus(t("common.error.server"), status));
				return;
			}
			if (status === 403) {
				ctx.swap = "none";
				failed(elt, t("common.error.forbidden"));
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
					// Before form-problems' hook, which runs after this one; the catalog is there, as for rendering.
					ctx.text = withText(ctx.text ?? "", translate);
					succeeded(elt);
				} else {
					failed(elt, withStatus(t("common.error.request"), status));
				}
				return;
			}
			if (status >= 400 && ctx.target === document.body) {
				failed(elt, withStatus(t("common.error.request"), status));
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
			failed(elt, t("common.error.unexpected"));
		},
	});
}

/** The number follows the text, so that no translation has to place it. */
const withStatus = (text: string, status: number): string => `${text} (${status})`;

/*
 * `#error-banner` (index.html) is shown while the last request of some element still in the page failed. Tracked per
 * element, not per request: one event can start several requests (e.g. HX-Trigger re-fetches), in any order, and one
 * succeeding must not hide another's failure. An element swapped out (e.g. re-rendered after a retry) no longer counts.
 */
const failedElements = new Set<Element>();

/** Shows the banner until `elt` succeeds or leaves the page. */
export function failed(elt: Element, message: string): void {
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
	if (outdated) showOutdated(); // also after a failure's text, or a boosted click, which swaps in a new banner
}

/** The page is being loaded again: further answers of the new version are dropped. */
let loading = false;
/** Loading the page again did not bring the server's version: the banner says so from now on. */
let outdated = false;

/**
 * Loads the Page URL the answer navigates to, else the current one, as a document: that brings the new bundle. At most
 * one reload per server version, so two servers of different versions behind one address cannot make the page reload
 * forever. A navigating answer is always followed: it is what the user asked for.
 */
function loadNewVersion(serverVersion: string, navigateTo: string | undefined): void {
	const first = firstMismatchWith(serverVersion);
	if (navigateTo) {
		loading = true;
		location.href = navigateTo;
	} else if (loading) {
		return;
	} else if (first) {
		loading = true;
		location.reload();
	} else {
		outdated = true;
		showOutdated();
	}
}

/** Remembered for the tab, across the reload. Without sessionStorage nothing would stop a loop: never reload then. */
function firstMismatchWith(serverVersion: string): boolean {
	const key = `tta-bundle-loaded-for-${serverVersion}`;
	try {
		if (sessionStorage.getItem(key)) return false;
		sessionStorage.setItem(key, "true");
		return true;
	} catch {
		return false;
	}
}

/** The URL of `HX-Redirect` or `HX-Location`, whose value is a path or a JSON object with `path`. */
function navigationOf(hx: {redirect?: string; location?: string}): string | undefined {
	if (hx.redirect) return hx.redirect;
	return hx.location?.startsWith("{") ? JSON.parse(hx.location).path : hx.location;
}

function showOutdated(): void {
	const banner = document.getElementById("error-banner");
	if (!banner) return;
	banner.textContent = t("common.error.outdated");
	banner.hidden = false;
}
