import {expect, Page, Route, test} from "@playwright/test";
import {heading, openRestaurant, requestTable, restaurantURL} from "./restaurant";

// A deploy while a page is open: each answer names the server's Bundle version (TTA-Bundle). One that differs from the
// page's is not rendered; the page is loaded again, once per version, and after that the banner asks the user to. The new
// server is played from the browser's side, by changing the answers' header.

const uiroute = (name: string) => new RegExp(`/uiroute/${name}(\\?|$)`);
const isAction = (url: URL) => url.pathname === "/reservations";
const banner = (page: Page) => page.locator("#error-banner");
const NEW_VERSION = "A new version is available. Please reload the page.";

/** Marks the document: the mark is gone after a full page load. */
const markDocument = (page: Page) => page.evaluate(() => void ((window as any).__sameDocument = true));
const sameDocument = (page: Page) => page.evaluate(() => (window as any).__sameDocument === true);

/** Passes the request on and answers with another Bundle version. */
async function fromNewServer(route: Route) {
	const response = await route.fetch();
	await route.fulfill({response, headers: {...response.headers(), "tta-bundle": "NEWSERVR"}});
}

/** The Action's answer, without reaching the server. */
const actionAnswer = (headers: Record<string, string>, status = 204) => (route: Route) =>
	route.fulfill({status, headers: {"TTA-Bundle": "NEWSERVR", ...headers}});

/** Seven persons fit no table, so a request that reaches the server seats nobody. */
const act = (page: Page) => requestTable(page, `Version ${Date.now()}`, 7);

test("the answers name the version of the page's own bundle", async ({page}) => {
	const [answer] = await Promise.all([
		page.waitForResponse((r) => uiroute("RestaurantPage").test(r.url())),
		openRestaurant(page),
	]);
	const src = await page.locator('script[src*="/hx-hono-"]').getAttribute("src");
	expect(src).toBe(`/js/hono/hx-hono-${answer.headers()["tta-bundle"]}.js`);
});

/** Counts the document loads from now on; a boosted Menu click is none. */
function countDocuments(page: Page): () => number {
	let documents = 0;
	page.on("request", (request) => {
		if (request.isNavigationRequest()) documents++;
	});
	return () => documents;
}

const follow = (page: Page, name: string) => page.getByRole("link", {name, exact: true}).click();

// These two use the Tables page's own route, which is fetched once per page load. The lists of the Restaurant page are
// also fetched whenever the push channel opens, at a moment a test cannot know.
test("a Component route of a new server reloads the page", async ({page}) => {
	await openRestaurant(page);
	const documents = countDocuments(page);
	// Once: the page loaded again has the new bundle.
	await page.route(uiroute("TablesPage"), fromNewServer, {times: 1});
	await follow(page, "Tables");
	await expect(heading(page, "Tables")).toBeVisible();
	await expect(page).toHaveURL("/tables");
	expect(documents()).toBe(1);
	await expect(banner(page)).toBeHidden();
});

test("a second mismatch shows the banner, which stays, and reloads no more", async ({page}) => {
	await openRestaurant(page);
	const documents = countDocuments(page);
	await page.route(uiroute("TablesPage"), fromNewServer);
	await follow(page, "Tables");
	await expect(banner(page)).toHaveText(NEW_VERSION);
	await expect(heading(page, "Tables")).toHaveCount(0); // not rendered
	// Another page, whose answers have the page's own version: rendered, and the banner is still there.
	await follow(page, "Kitchen");
	await expect(heading(page, "Kitchen")).toBeVisible();
	await expect(banner(page)).toHaveText(NEW_VERSION);
	expect(documents()).toBe(1);
});

test("an Action's answer of a new server reloads the page and fires no event", async ({page}) => {
	await openRestaurant(page);
	await markDocument(page);
	// In sessionStorage, since the reload ends this document.
	await page.evaluate(() => document.body.addEventListener("ReservationAccepted", () => sessionStorage.setItem("fired", "true")));
	await page.route(isAction, actionAnswer({"HX-Trigger": "ReservationAccepted"}));
	await Promise.all([page.waitForEvent("load"), act(page)]);
	await expect(page).toHaveURL(restaurantURL);
	await expect(heading(page, "Restaurant")).toBeVisible();
	expect(await sameDocument(page)).toBe(false);
	expect(await page.evaluate(() => sessionStorage.getItem("fired"))).toBeNull();
});

test("problem details of a new server reload the page", async ({page}) => {
	await openRestaurant(page);
	await markDocument(page);
	await page.route(isAction, actionAnswer({"Content-Type": "application/problem+json"}, 400));
	await Promise.all([page.waitForEvent("load"), act(page)]);
	await expect(heading(page, "Restaurant")).toBeVisible();
	expect(await sameDocument(page)).toBe(false);
});

for (const [header, value] of [
	["HX-Redirect", "/tables"],
	["HX-Location", "/tables"],
	["HX-Location", '{"path": "/tables"}'],
]) {
	test(`an Action's ${header} ${value} of a new server is a document load`, async ({page}) => {
		await openRestaurant(page);
		await markDocument(page);
		await page.route(isAction, actionAnswer({[header]: value}));
		await act(page);
		await expect(page).toHaveURL("/tables");
		await expect(heading(page, "Tables")).toBeVisible();
		expect(await sameDocument(page)).toBe(false);
	});
}

test("an answer that names no version is rendered", async ({page}) => {
	await page.route(uiroute("RestaurantPage"), async (route) => {
		const response = await route.fetch();
		const {"tta-bundle": _, ...headers} = response.headers();
		await route.fulfill({response, headers});
	});
	await openRestaurant(page);
	await expect(banner(page)).toBeHidden();
});
