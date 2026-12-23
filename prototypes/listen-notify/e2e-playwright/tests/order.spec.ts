import {expect, test} from "@playwright/test";
import {DECIDED, freeAllTables, heading, occupiedRow, openPage, openRestaurant, seatGuests} from "./restaurant";

// The orders, from the order slice of the htmx-hono UI: an order is placed at an occupied table, listed at the table
// and on the Kitchen page, and goes with the guests when they leave.
// Without Kafka an order is "in the kitchen" at once.
// Delete this spec with feature.order.

// The tables are shared by every test: each starts with all of them free, so without orders, on the Restaurant page.
test.beforeEach(async ({page}) => {
	await freeAllTables(page);
});

test("the Kitchen page shows no order while nobody ordered", async ({page}) => {
	await openPage(page, "Kitchen");
	await expect(heading(page, "Kitchen")).toBeVisible();
	await expect(page.locator("#kitchen-orders")).toContainText("No orders yet.");
});

test("a field the server rejects shows its problem detail on the order form", async ({page}) => {
	const {row} = await seatGuests(page, `Lang ${Date.now()}`, 2);
	await row.getByLabel("Meal or beverage").fill("   "); // passes `required`; only the server knows it is blank
	await row.getByLabel("Quantity").fill("2");
	await row.getByRole("button", {name: "Send to kitchen"}).click();
	const item = row.getByLabel("Meal or beverage");
	await expect.poll(() => item.evaluate((e: HTMLInputElement) => e.validationMessage)).toBe("must not be blank");
	await expect(item).toHaveValue("   ");
	await expect(page.locator("#error-banner")).toBeHidden();
	await expect(row.getByText("No orders yet.")).toBeVisible();
});

test("an order at an occupied table is listed at the table and on the Kitchen page", async ({page}) => {
	const item = `soup ${Date.now()}`; // unique per run
	const {table, row} = await seatGuests(page, `Braun ${Date.now()}`, 2);
	await expect(row.getByText("No orders yet.")).toBeVisible();
	await row.getByLabel("Meal or beverage").fill(item);
	await row.getByLabel("Quantity").fill("2");
	await row.getByRole("button", {name: "Send to kitchen"}).click();
	await expect(row.getByLabel("Meal or beverage")).toHaveValue(""); // the form re-fetches empty
	await expect(row.getByLabel("Quantity")).toHaveValue("");
	const list = page.locator(`#table-order-list-${table}`);
	await expect(list).toContainText(`2× ${item} in the kitchen`);
	await openPage(page, "Kitchen");
	const kitchen = page.locator("#kitchen-orders tr").filter({hasText: item});
	await expect(kitchen.locator("td")).toHaveText([String(table), `2× ${item}`, "in the kitchen"], {timeout: 30_000});
});

test("text typed into an order form survives a re-fetch another page caused, until new guests sit there", async ({context, page}) => {
	const first = `Krause ${Date.now()}`;
	const {row} = await seatGuests(page, first, 2);
	const other = await context.newPage();
	try {
		await openRestaurant(other);
		const typed = occupiedRow(other, first, 2).getByLabel("Meal or beverage");
		await typed.fill("half a sent");

		// Other guests are seated: the occupied tables re-fetch on the other page too.
		const second = `Hofmann ${Date.now()}`;
		await seatGuests(page, second, 4);
		await expect(occupiedRow(other, second, 4).getByLabel("Meal or beverage")).toBeVisible({timeout: DECIDED});
		await expect(typed).toHaveValue("half a sent");

		// The first guests' table goes to new ones: they get an empty form, not the text typed for the first.
		await row.getByRole("button", {name: "Guests leave"}).click();
		await expect(row).toHaveCount(0);
		const third = `Albrecht ${Date.now()}`;
		await seatGuests(page, third, 2);
		await expect(occupiedRow(other, third, 2).getByLabel("Meal or beverage")).toHaveValue("", {timeout: DECIDED});
	} finally {
		await other.close();
	}
});

test("guests leaving take the table's orders with them", async ({page}) => {
	const item = `pasta ${Date.now()}`;
	const {row} = await seatGuests(page, `Vogel ${Date.now()}`, 4);
	await row.getByLabel("Meal or beverage").fill(item);
	await row.getByLabel("Quantity").fill("1");
	await row.getByRole("button", {name: "Send to kitchen"}).click();
	await expect(row).toContainText(`1× ${item} in the kitchen`, {timeout: 30_000});
	await openPage(page, "Kitchen");
	await expect(page.locator("#kitchen-orders tr").filter({hasText: item})).toHaveCount(1);
	await openPage(page, "Restaurant");
	await page.getByRole("button", {name: "Guests leave"}).click();
	await expect(page.getByText("No table is occupied.")).toBeVisible();
	await openPage(page, "Kitchen");
	await expect(page.locator("#kitchen-orders")).toContainText("No orders yet.");
	await expect(page.locator("#kitchen-orders tr").filter({hasText: item})).toHaveCount(0);
});

test("another page shows an order and the guests leaving without a reload", async ({context, page}) => {
	const item = `salad ${Date.now()}`;
	const {row} = await seatGuests(page, `Neumann ${Date.now()}`, 2);
	const other = await context.newPage();
	try {
		await openRestaurant(other);
		await openPage(other, "Kitchen"); // the menu swaps the page: no navigation, one channel
		const kitchen = other.locator("#kitchen-orders tr").filter({hasText: item});
		await expect(kitchen).toHaveCount(0);

		await row.getByLabel("Meal or beverage").fill(item);
		await row.getByLabel("Quantity").fill("3");
		await row.getByRole("button", {name: "Send to kitchen"}).click();
		await expect(kitchen).toContainText(`3× ${item}`, {timeout: DECIDED});

		await row.getByRole("button", {name: "Guests leave"}).click();
		await expect(kitchen).toHaveCount(0, {timeout: DECIDED});
	} finally {
		await other.close();
	}
});
