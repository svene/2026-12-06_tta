import {failed} from "./hx-hono";
import {catalogLoaded, chooseLanguage, isCatalogLoaded, languageName, offered, shownLanguage, t} from "./i18n";
import type {PlainCode} from "./translator";

declare const htmx: any;

/**
 * One page as the browser needs it: its Page URL, its title (a Message code, translated when shown), and the URLs of
 * its Component routes, in order.
 */
export type PageTableEntry = {path: string; title: PlainCode; urls: readonly string[]};

/**
 * Registers the `page-table` htmx 4 extension, which fills the shell (index.html) from the Page table: the Menu
 * (`#menu`) with one link per page, `#app` with one placeholder per Component route of the page `location.pathname`
 * names, and the document title. The shell holds no text, so the app's name (`#app-name`) and the language switcher
 * (`#language`) are drawn here too. Called once, by the esbuild entry app/main.ts.
 *
 * The server answers every Page URL with the same shell, so this runs for a document load, for a boosted Menu click
 * and for back and forward alike: each of them processes a new, empty `#app`.
 *
 * Gotchas:
 * - `htmx_before_process` runs before htmx looks for `hx-*` attributes and links to boost, so what it adds is
 *   processed like markup of the shell. Filled any later, the placeholders would not load and the links not be boosted.
 *   The navbar has to wait for the Message catalog when the document loads, and is then given to `htmx.process`. The
 *   placeholders don't wait: their requests start at once, and the `hono` extension has the answers wait.
 * - htmx pushes the URL before it swaps, so `location` already names the new page here.
 * - htmx processes what it swapped in one element at a time: `elt` is the `<body>`, or only one of its children. So the
 *   Menu and `#app` are looked up separately.
 * - The shell has no `<title>`, so a swap leaves the title of the page before: `htmx_finally_swap` sets the new page's.
 */
export function registerPageTableExtension(pages: readonly PageTableEntry[]): void {
	const currentPage = () => pages.find((page) => page.path === location.pathname);
	const setTitle = () => {
		if (!isCatalogLoaded()) return;
		const page = currentPage();
		document.title = page ? `${t(page.title)} - ${t("app.name")}` : t("app.name");
	};
	const fillNavbar = (navbar: Element, menu: Element) => {
		menu.append(...pages.map(menuLink));
		navbar.querySelector("#app-name")?.append(t("app.name"));
		navbar.querySelector("#language")?.append(languageSwitcher());
		setTitle();
	};

	htmx.registerExtension("page-table", {
		htmx_before_process: (elt: Element) => {
			const menu = find(elt, "#menu");
			const navbar = menu?.closest("nav");
			if (menu && navbar && !menu.hasChildNodes()) {
				if (isCatalogLoaded()) {
					fillNavbar(navbar, menu);
				} else {
					void catalogLoaded.then(() => {
						if (menu.hasChildNodes()) return;
						fillNavbar(navbar, menu);
						htmx.process(menu);
					});
				}
			}

			const app = find(elt, "#app");
			if (!app || app.hasChildNodes()) return;
			setTitle();
			const page = currentPage();
			if (page) {
				app.append(...page.urls.map(placeholder));
			} else {
				// The server answers the shell only for a Page URL, so its Page table is newer than this bundle's.
				void catalogLoaded.then(() => failed(app, t("common.error.unavailable")));
			}
		},

		htmx_finally_swap: () => {
			setTitle();
		},
	});
}

function find(elt: Element, selector: string): Element | null {
	return elt.matches(selector) ? elt : elt.querySelector(selector);
}

function menuLink(page: PageTableEntry): Element {
	const link = document.createElement("a");
	link.className = "navbar-item";
	link.href = page.path;
	link.textContent = t(page.title);
	return link;
}

/** One entry per language, named in that language. Choosing one loads the page again; input not yet sent is lost. */
function languageSwitcher(): Element {
	const select = document.createElement("select");
	select.setAttribute("aria-label", t("app.language"));
	select.append(...offered.map((tag) => {
		const option = new Option(languageName(tag), tag, false, tag === shownLanguage());
		option.lang = tag;
		return option;
	}));
	select.addEventListener("change", () => chooseLanguage(select.value));
	const control = document.createElement("div");
	control.className = "select";
	control.append(select);
	return control;
}

/** Loads its Component route as soon as htmx processes it. */
function placeholder(url: string): Element {
	const div = document.createElement("div");
	div.setAttribute("hx-get", url);
	div.setAttribute("hx-trigger", "load");
	return div;
}
