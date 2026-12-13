import {expect, Page, test} from "@playwright/test";

// The table reservation on the Restaurant page, from the htmx-hono reservation slice: envelopes rendered in the
// browser, the browser-blocked and server-reported invalid input, the 204 + HX-Trigger re-fetch, and the 5xx banner.
// Delete this spec with feature.reservation.

// Component routes live under /uiroute/{name}; anchored, so ReservationList would not also match ReservationListItem.
const uiroute = (name: string) => new RegExp(`/uiroute/${name}(\\?|$)`);

// index.html is a shell: it loads the Restaurant page, whose ReservationPage arrives with a load-triggered
// GET /uiroute/ReservationPage.
async function gotoReservations(page: Page) {
	await page.goto("/");
	await expect(page.getByRole("heading", {name: "Table reservation"})).toBeVisible();
}

test("the page is rendered from the ReservationPage envelope", async ({page}) => {
	await gotoReservations(page);
	await expect(page.getByRole("button", {name: "Reserve table"})).toBeVisible();
	await expect(page.locator("#error-banner")).toBeHidden();
});

test("the browser blocks a field its constraints rule out, before any request", async ({page}) => {
	await gotoReservations(page);
	const posts: string[] = [];
	page.on("request", (r) => { if (r.method() === "POST") posts.push(r.url()); });
	await page.getByLabel("Name").fill("Bob");
	await page.getByLabel("Persons").fill("0"); // min=1, from @Positive or the hand-written constraints
	await page.getByRole("button", {name: "Reserve table"}).click();
	await expect(page.locator("#reservation-persons:user-invalid")).toHaveCount(1);
	expect(await page.getByLabel("Persons").evaluate((e: HTMLInputElement) => e.validity.rangeUnderflow)).toBe(true);
	expect(posts).toEqual([]);
});

test("a field the server rejects shows its problem detail natively and keeps the input", async ({page}) => {
	await gotoReservations(page);
	await page.getByLabel("Name").fill("   "); // passes `required`; only the server knows it is blank
	await page.getByLabel("Persons").fill("2");
	await Promise.all([
		page.waitForResponse((r) => r.request().method() === "POST" && r.status() === 400),
		page.getByRole("button", {name: "Reserve table"}).click(),
	]);
	const name = page.getByLabel("Name");
	await expect.poll(() => name.evaluate((e: HTMLInputElement) => e.validationMessage)).toBe("must not be blank");
	await expect(page.locator("#reservation-name:user-invalid")).toHaveCount(1);
	await expect(name).toHaveValue("   ");
	await expect(page.locator("#error-banner")).toBeHidden();
	await name.fill("Bob"); // the next edit clears the server's message
	expect(await name.evaluate((e: HTMLInputElement) => e.validationMessage)).toBe("");
});

test("adding re-fetches the list and an empty form", async ({page}) => {
	const name = `Ada ${Date.now()}`; // accepted reservations outlive a test: unique per run
	await gotoReservations(page);
	await page.getByLabel("Name").fill(name);
	await page.getByLabel("Persons").fill("3");
	await Promise.all([
		page.waitForResponse((r) => uiroute("ReservationList").test(r.url())),
		page.getByRole("button", {name: "Reserve table"}).click(),
	]);
	await expect(page.getByRole("listitem").filter({hasText: `${name}: table for 3`})).toBeVisible();
	await expect(page.getByLabel("Name")).toHaveValue("");
	await expect(page.getByLabel("Persons")).toHaveValue("");
});

test("a 5xx shows the banner and swaps nothing", async ({page}) => {
	await gotoReservations(page);
	await page.route(uiroute("ReservationList"), (route) =>
		route.fulfill({status: 500, contentType: "text/html", body: "<h1>Internal Server Error</h1>"}));
	await page.getByLabel("Name").fill("Bob");
	await page.getByLabel("Persons").fill("1");
	// Wait for the failed re-fetch itself: asserting that nothing was swapped is only meaningful after it.
	await Promise.all([
		page.waitForResponse((r) => uiroute("ReservationList").test(r.url()) && r.status() === 500),
		page.getByRole("button", {name: "Reserve table"}).click(),
	]);
	await expect(page.locator("#error-banner")).toBeVisible();
	await expect(page.getByRole("heading", {name: "Internal Server Error"})).toHaveCount(0);
	await expect(page.getByRole("heading", {name: "Table reservation"})).toBeVisible();
});
