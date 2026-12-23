import {expect, type Route, test} from "@playwright/test";
import {freeAllTables, openPage, openRestaurant, seatGuests} from "./restaurant";

// The push channel (GET /ui-events): every page opens it once, and on every opening, the first time included, its
// components that list ChannelOpened fetch again. A page whose channel was down therefore shows what it missed as soon
// as the channel is back. Delete this spec with the channel.

// The tables are shared by every test: each starts with all of them free, so without orders.
test.beforeEach(async ({page}) => {
	await freeAllTables(page);
});

test("a page catches up on what it missed while its channel was down", async ({context, page}) => {
	const item = `salad ${Date.now()}`; // unique per run
	const watcher = await context.newPage();
	try {
		await openRestaurant(watcher);
		await openPage(watcher, "Kitchen");
		await expect(watcher.locator("#kitchen-orders")).toContainText("No orders yet.");
		await watcher.evaluate(() => {
			(window as any).__opened = 0;
			document.body.addEventListener("ChannelOpened", () => (window as any).__opened++);
		});

		// The watcher's channel closes (its element leaves the page), and the order is placed meanwhile.
		await watcher.evaluate(() => document.querySelector("[hx-sse\\:connect]")!.remove());
		const {row} = await seatGuests(page, `Keller ${Date.now()}`, 2);
		await row.getByLabel("Meal or beverage").fill(item);
		await row.getByLabel("Quantity").fill("1");
		await row.getByRole("button", {name: "Send to kitchen"}).click();
		await expect(row).toContainText(`1× ${item}`);

		// The channel opens again: ChannelOpened makes the Kitchen list fetch again, without a reload.
		await watcher.evaluate(() => {
			const channel = document.createElement("div");
			channel.setAttribute("hx-sse:connect", "/ui-events");
			channel.setAttribute("hx-ui-events", "");
			document.body.prepend(channel);
			(window as any).htmx.process(channel);
		});
		await expect.poll(() => watcher.evaluate(() => (window as any).__opened), {timeout: 60_000}).toBeGreaterThan(0);
		await expect(watcher.locator("#kitchen-orders tr").filter({hasText: item})).toHaveCount(1, {timeout: 60_000});
	} finally {
		await watcher.close();
	}
});

// A page whose very first GET /ui-events fails: hx-sse reconnects only a stream that has been open once, so the
// hx-ui-events extension retries the first connect itself, with a growing delay, until the channel opens.
// The longer the block lasts, the longer the next delay: these tests allow for it.
for (const [name, blocked] of [
	["is blocked", (route: Route) => route.abort()],
	["answers 503", (route: Route) => route.fulfill({status: 503, body: "down"})],
] as const) {
	test(`a page whose first connect ${name} opens the channel when it works again`, async ({context, page}) => {
		test.setTimeout(120_000);
		const item = `soup ${Date.now()}`; // unique per run
		const watcher = await context.newPage();
		try {
			await watcher.route("**/ui-events", blocked);
			await openRestaurant(watcher);
			await openPage(watcher, "Kitchen");
			await expect(watcher.locator("#kitchen-orders")).toContainText("No orders yet.");

			const {row} = await seatGuests(page, `Keller ${Date.now()}`, 2);
			await row.getByLabel("Meal or beverage").fill(item);
			await row.getByLabel("Quantity").fill("1");
			await row.getByRole("button", {name: "Send to kitchen"}).click();
			await expect(row).toContainText(`1× ${item}`);
			await expect(watcher.locator("#kitchen-orders tr").filter({hasText: item})).toHaveCount(0);

			await watcher.unroute("**/ui-events");
			await expect(watcher.locator("#kitchen-orders tr").filter({hasText: item})).toHaveCount(1, {timeout: 60_000});
		} finally {
			await watcher.close();
		}
	});
}

test("a page whose first connect is retried opens one stream only", async ({context}) => {
	test.setTimeout(120_000);
	const watcher = await context.newPage();
	try {
		const responses: number[] = [];
		watcher.on("response", (response) => {
			if (new URL(response.url()).pathname === "/ui-events") responses.push(response.status());
		});
		await watcher.route("**/ui-events", (route) => route.abort());
		await openRestaurant(watcher);
		await openPage(watcher, "Kitchen");
		await watcher.evaluate(() => {
			(window as any).__opened = 0;
			document.body.addEventListener("ChannelOpened", () => (window as any).__opened++);
			// The channel element is processed again while the channel is down: still one stream.
			(window as any).htmx.process(document.querySelector("[hx-sse\\:connect]")!);
		});

		await watcher.unroute("**/ui-events");
		await expect.poll(() => watcher.evaluate(() => (window as any).__opened), {timeout: 60_000}).toBeGreaterThan(0);
		// A second stream would show up within 2 s. Absence cannot be awaited, so this is the one deliberate fixed wait.
		await watcher.evaluate(() => new Promise((resolve) => setTimeout(resolve, 2_000)));
		expect(await watcher.evaluate(() => (window as any).__opened)).toBe(1);
		expect(responses.filter((status) => status === 200)).toHaveLength(1);
	} finally {
		await watcher.close();
	}
});
