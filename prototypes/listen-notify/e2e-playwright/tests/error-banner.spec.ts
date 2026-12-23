import {expect, test} from "@playwright/test";
import {openRestaurant, requestTable} from "./restaurant";

// The error banner: a 5xx from the server is shown in #error-banner and swaps nothing, so the page stays as it was. The
// server is made to fail by answering the request itself from the browser's side, since no page has a button for it.

// Component routes live under /uiroute/{name}; anchored, so PendingBookings would not also match PendingBooking.
const uiroute = (name: string) => new RegExp(`/uiroute/${name}(\\?|$)`);

const failure = {status: 500, contentType: "text/html", body: "<h1>Internal Server Error</h1>"};

test("a failing Action shows the banner and keeps the page and the input", async ({page}) => {
	await openRestaurant(page);
	await expect(page.locator("#error-banner")).toBeHidden();
	await page.route((url) => url.pathname === "/reservations", (route) =>
		route.request().method() === "POST" ? route.fulfill(failure) : route.fallback());
	await page.getByLabel("Name").fill("Bob");
	await page.getByLabel("Persons").fill("2");
	await Promise.all([
		page.waitForResponse((r) => r.request().method() === "POST" && r.status() === 500),
		page.getByRole("button", {name: "Reserve table"}).click(),
	]);
	await expect(page.locator("#error-banner")).toHaveText("Server error. Please try again. (500)");
	await expect(page.getByRole("heading", {name: "Internal Server Error"})).toHaveCount(0);
	await expect(page.getByRole("heading", {name: "Table reservation"})).toBeVisible();
	await expect(page.getByLabel("Name")).toHaveValue("Bob");
});

test("a failing re-fetch shows the banner and swaps nothing", async ({page}) => {
	await openRestaurant(page);
	await page.route(uiroute("PendingBookings"), (route) => route.fulfill(failure));
	// Seven persons fit no table, so the request seats nobody and leaves no state that other tests see.
	// Wait for the failed re-fetch itself: asserting that nothing was swapped is only meaningful after it.
	await Promise.all([
		page.waitForResponse((r) => uiroute("PendingBookings").test(r.url()) && r.status() === 500),
		requestTable(page, `Error ${Date.now()}`, 7),
	]);
	await expect(page.locator("#error-banner")).toBeVisible();
	await expect(page.getByRole("heading", {name: "Internal Server Error"})).toHaveCount(0);
	await expect(page.getByRole("heading", {name: "Table reservation"})).toBeVisible();
});
