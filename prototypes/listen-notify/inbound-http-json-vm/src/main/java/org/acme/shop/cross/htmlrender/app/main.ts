import {registerFormProblemsExtension} from "../infra/form-problems";
import {registerHonoExtension} from "../infra/hx-hono";
import {registerUiEventsExtension} from "../infra/hx-ui-events";
import {t} from "../infra/i18n";
import {registerPageTableExtension} from "../infra/page-table";
import {nameUrl} from "./api";
import {PageEntry, pages} from "./pages";
import {routes} from "./routes";

/**
 * The esbuild entry: registers the `hono` htmx extension with this app's routes, then `form-problems`, which shows a
 * form's problem details on its fields once `hono` has stopped their swap, `ui-events`, which turns the push
 * channel's messages (hx-sse) into UI events on the body, and `page-table`, which fills the shell with the Menu, the
 * language switcher and the page of the URL.
 *
 * This bundle runs once per document: a boosted click, back and forward swap the body and do not run it again. So code
 * that must run once belongs here or in the shell's <head>, never in a script inside <body>.
 */
registerHonoExtension(routes);
registerFormProblemsExtension(() => t("common.error.request"));
registerUiEventsExtension();
registerPageTableExtension(Object.values<PageEntry>(pages).map(({path, title, routes}) => ({
	path,
	title,
	urls: routes.map(({name, query}) => nameUrl(name) + (query ? `?${query}` : "")),
})));
