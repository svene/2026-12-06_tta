import {expect, Page, Request, test} from "@playwright/test";
import {freeAllTables, heading, openRestaurant, PageName, requestTable, restaurantURL, seatGuests} from "./restaurant";

// Navigation between Page URLs: / redirects to the default page, the first of the Menu; a Menu click is a boosted link:
// it swaps the whole body without a document load and pushes its Page URL, and the push channel stays open across it; a
// component swap pushes nothing; a deep link, a reload, back and forward show the page of the URL; a page that fails to
// load shows the banner and keeps the page and its URL.
// Uses the pages of the Page table: adapt it when they change.

const restaurant = restaurantURL; // UiPage.Restaurant, the default page
const tables = "/tables"; // UiPage.Tables
const kitchen = "/kitchen"; // UiPage.Kitchen

const isPage = (path: string) => (url: URL) => url.pathname === path;
const isFragmentRequest = (request: Request) => request.headers()["hx-request"] === "true";

/** Marks the document: the mark is gone after a full page load, and stays across htmx swaps. */
async function markDocument(page: Page) {
	await page.evaluate(() => ((window as any).__sameDocument = true));
}

async function sameDocument(page: Page): Promise<boolean> {
	return page.evaluate(() => (window as any).__sameDocument === true);
}

async function gotoRestaurant(page: Page) {
	await page.goto(restaurant);
	await expectPage(page, "Restaurant");
	await markDocument(page);
}

async function followMenuLink(page: Page, name: PageName, path: string) {
	await Promise.all([
		page.waitForResponse((r) => isPage(path)(new URL(r.url())) && isFragmentRequest(r.request())),
		page.getByRole("link", {name, exact: true}).click(),
	]);
	await expect(page).toHaveURL(path);
}

/** The page is shown: its heading and title, and no other page's heading. */
async function expectPage(page: Page, name: PageName) {
	await expect(heading(page, name)).toBeVisible();
	await expect(page).toHaveTitle(new RegExp(`^${name}\\b`));
	for (const other of (["Restaurant", "Tables", "Kitchen"] as PageName[]).filter((p) => p !== name)) {
		await expect(heading(page, other)).toHaveCount(0);
	}
}

test("/ redirects to the default page", async ({page}) => {
	await page.goto("/");
	await expect(page).toHaveURL(restaurant);
	await expectPage(page, "Restaurant");
	await expect(page.getByRole("navigation").getByRole("link").first()).toHaveAttribute("href", restaurant);
});

test("/ answers a 302, an unknown path a 404", async ({request}) => {
	const root = await request.get("/", {maxRedirects: 0});
	expect(root.status()).toBe(302);
	expect(root.headers()["location"]).toBe(restaurant);
	expect((await request.get("/no-such-page")).status()).toBe(404);
});

test("a deep link shows its page", async ({page}) => {
	await page.goto(kitchen);
	await expect(page).toHaveURL(kitchen);
	await expectPage(page, "Kitchen");
	await page.goto(tables);
	await expect(page).toHaveURL(tables);
	await expectPage(page, "Tables");
});

test("reload shows the page of the URL", async ({page}) => {
	await gotoRestaurant(page);
	await page.reload();
	await expect(page).toHaveURL(restaurant);
	await expectPage(page, "Restaurant");
	expect(await sameDocument(page)).toBe(false);
});

test("the Menu links navigate without a document load and push each Page URL", async ({page}) => {
	await gotoRestaurant(page);
	await followMenuLink(page, "Tables", tables);
	await expectPage(page, "Tables");
	await followMenuLink(page, "Kitchen", kitchen);
	await expectPage(page, "Kitchen");
	await followMenuLink(page, "Restaurant", restaurant);
	await expectPage(page, "Restaurant");
	expect(await sameDocument(page)).toBe(true);
});

test("back, forward and reload show the page of the URL", async ({page}) => {
	await gotoRestaurant(page);
	await followMenuLink(page, "Tables", tables);
	await followMenuLink(page, "Kitchen", kitchen);
	await page.goBack();
	await expect(page).toHaveURL(tables);
	await expectPage(page, "Tables");
	await page.goBack();
	await expect(page).toHaveURL(restaurant);
	await expectPage(page, "Restaurant");
	await page.goForward();
	await expect(page).toHaveURL(tables);
	await expectPage(page, "Tables");
	await page.goForward();
	await expect(page).toHaveURL(kitchen);
	await page.reload();
	await expect(page).toHaveURL(kitchen);
	await expectPage(page, "Kitchen");
});

test("back and forward reach an entry first loaded as a document", async ({page}) => {
	await page.goto(kitchen);
	await expectPage(page, "Kitchen");
	await page.goto(restaurant);
	await expectPage(page, "Restaurant");
	await followMenuLink(page, "Tables", tables);
	await expectPage(page, "Tables");
	await page.goBack();
	await expect(page).toHaveURL(restaurant);
	await expectPage(page, "Restaurant");
	await page.goBack();
	await expect(page).toHaveURL(kitchen);
	await expectPage(page, "Kitchen");
	await page.goForward();
	await expect(page).toHaveURL(restaurant);
	await expectPage(page, "Restaurant");
});

test("a component swap pushes nothing", async ({page}) => {
	await gotoRestaurant(page);
	const before = await page.evaluate(() => history.length);
	// Seven persons fit no table, so the request seats nobody.
	await Promise.all([
		page.waitForResponse((r) => /\/uiroute\/PendingBookings(\?|$)/.test(r.url())),
		requestTable(page, `Grace ${Date.now()}`, 7),
	]);
	await expect(page).toHaveURL(restaurant);
	expect(await page.evaluate(() => history.length)).toBe(before);
});

test("a booking works after a boosted navigation", async ({page}) => {
	await freeAllTables(page);
	await gotoRestaurant(page);
	await followMenuLink(page, "Tables", tables);
	await followMenuLink(page, "Restaurant", restaurant);
	const {row} = await seatGuests(page, `Keller ${Date.now()}`, 2);
	await expect(row).toBeVisible();
	expect(await sameDocument(page)).toBe(true);
});

test("the push channel is opened once across Menu clicks, back and forward", async ({page}) => {
	const streams: string[] = [];
	page.on("request", (request) => {
		if (new URL(request.url()).pathname === "/ui-events") streams.push(request.url());
	});
	await gotoRestaurant(page);
	await expect.poll(() => streams.length).toBe(1);
	await followMenuLink(page, "Tables", tables);
	await followMenuLink(page, "Kitchen", kitchen);
	await followMenuLink(page, "Restaurant", restaurant);
	await page.goBack();
	await expectPage(page, "Kitchen");
	await page.goBack();
	await expectPage(page, "Tables");
	await page.goForward();
	await expectPage(page, "Kitchen");
	// A second stream would show up within 2 s. Absence cannot be awaited, so this is the one deliberate fixed wait.
	await page.evaluate(() => new Promise((resolve) => setTimeout(resolve, 2_000)));
	expect(streams).toHaveLength(1);
	expect(await sameDocument(page)).toBe(true);
	await expect(page.locator("#ui-events-channel")).toHaveCount(1);
});

test("a pushed event still re-fetches the list after navigation", async ({context, page}) => {
	await freeAllTables(page);
	const item = `salad ${Date.now()}`; // unique per run
	await gotoRestaurant(page);
	await followMenuLink(page, "Kitchen", kitchen);
	await followMenuLink(page, "Tables", tables);
	await followMenuLink(page, "Kitchen", kitchen);
	await expect(page.locator("#kitchen-orders")).toContainText("No orders yet.");
	const other = await context.newPage();
	try {
		await openRestaurant(other);
		const {row} = await seatGuests(other, `Keller ${Date.now()}`, 2);
		await row.getByLabel("Meal or beverage").fill(item);
		await row.getByLabel("Quantity").fill("1");
		await row.getByRole("button", {name: "Send to kitchen"}).click();
		await expect(row).toContainText(`1× ${item}`);
		await expect(page.locator("#kitchen-orders tr").filter({hasText: item})).toHaveCount(1, {timeout: 30_000});
	} finally {
		await other.close();
	}
});

test("a page that fails to load shows the banner and keeps the page and its URL", async ({page}) => {
	await gotoRestaurant(page);
	const tablesPage = isPage(tables); // one function for both: unroute finds the route by identity
	for (const status of [404, 503]) {
		await page.route(tablesPage, (route) => route.fulfill({status, contentType: "text/html", body: "<h1>Broken</h1>"}));
		await page.getByRole("link", {name: "Tables", exact: true}).click();
		await expect(page.locator("#error-banner")).toContainText(String(status));
		await expect(page).toHaveURL(restaurant);
		await expectPage(page, "Restaurant");
		await expect(page.getByRole("heading", {name: "Broken"})).toHaveCount(0);
		await page.unroute(tablesPage);
	}
	expect(await sameDocument(page)).toBe(true);
	await followMenuLink(page, "Tables", tables);
	await expectPage(page, "Tables");
	await expect(page.locator("#error-banner")).toBeHidden();
});
