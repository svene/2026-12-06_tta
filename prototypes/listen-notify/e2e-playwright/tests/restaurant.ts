import {expect, Locator, Page} from "@playwright/test";

// What the specs share: how to open the pages, request a table and clear the restaurant. The five tables and their
// guests live in the app's memory, so a spec that seats guests starts with freeAllTables and gives every guest a name
// of its own.

/** The Page URL of UiPage.Restaurant, the default page. */
export const restaurantURL = "/restaurant";

/** A request is decided after restaurant.confirm-delay (playwright.config.ts), then the server pushes ReservationConfirmed. */
export const DECIDED = 15_000;

export type PageName = "Restaurant" | "Tables" | "Kitchen";

/** The page's h1. */
export const heading = (page: Page, name: PageName) => page.getByRole("heading", {name, exact: true, level: 1});

export async function openRestaurant(page: Page) {
	await page.goto(restaurantURL);
	await expect(heading(page, "Restaurant")).toBeVisible();
}

/** Follows the menu link. */
export async function openPage(page: Page, name: PageName) {
	await page.getByRole("link", {name, exact: true}).click();
	await expect(heading(page, name)).toBeVisible();
}

export async function requestTable(page: Page, name: string, persons: number) {
	await page.getByLabel("Name").fill(name);
	await page.getByLabel("Persons").fill(String(persons));
	await page.getByRole("button", {name: "Reserve table"}).click();
}

/** A request the restaurant has not decided yet. */
export const waiting = (page: Page, name: string) =>
	page.locator('[data-booking-state="waiting"]').filter({hasText: name});

/** The row of the occupied table where these guests sit, e.g. "Miller, 3 persons". */
export const occupiedRow = (page: Page, name: string, persons: number) =>
	page.locator("#occupied-tables > .box").filter({hasText: `${name}, ${persons} persons`});

/** Requests a table and waits until the guests sit at one; returns its number and its row. */
export async function seatGuests(page: Page, name: string, persons: number): Promise<{table: number; row: Locator}> {
	await requestTable(page, name, persons);
	const row = occupiedRow(page, name, persons);
	await expect(row).toBeVisible({timeout: DECIDED});
	const text = (await row.locator(".has-text-weight-semibold").textContent()) ?? "";
	const table = Number(/^\s*Table (\d+) /.exec(text)?.[1]);
	expect(table, `the table of "${text}"`).toBeGreaterThan(0);
	return {table, row};
}

/** Opens the Restaurant page and lets every guest leave: the tables are free, and so are their orders. */
export async function freeAllTables(page: Page) {
	await openRestaurant(page);
	const leave = page.getByRole("button", {name: "Guests leave"});
	for (let left = await leave.count(); left > 0; left--) {
		await leave.first().click();
		await expect(leave).toHaveCount(left - 1);
	}
	await expect(page.getByText("No table is occupied.")).toBeVisible();
}
