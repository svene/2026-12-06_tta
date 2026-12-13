import {expect, Page, test} from "@playwright/test";

// Field validation on the Frontend demo page, from the frontenddemo slice: the browser blocks what the Field
// constraints of the inputs tell it, before any request; what reaches the server and breaks a constraint comes back
// as 400 problem details and shows at its field. Delete this spec with feature.frontenddemo.

// index.html loads the Restaurant page; the menu link swaps #app for the Frontend demo page, whose FrontendDemoPage
// arrives with a load-triggered GET /uiroute/FrontendDemoPage.
async function gotoFrontendDemo(page: Page) {
	await page.goto("/");
	await expect(page.getByRole("heading", {name: "Restaurant"})).toBeVisible();
	await page.getByRole("link", {name: "Frontend demo"}).click();
	await expect(page.getByRole("heading", {name: "Frontend demo"})).toBeVisible();
}

/** Collects the POSTs the page sends from now on. */
function posts(page: Page): string[] {
	const sent: string[] = [];
	page.on("request", (r) => { if (r.method() === "POST") sent.push(r.url()); });
	return sent;
}

async function validationMessage(page: Page, label: string): Promise<string> {
	return page.getByLabel(label, {exact: true}).evaluate((e: HTMLInputElement) => e.validationMessage);
}

test("the page is rendered from the FrontendDemoPage envelope", async ({page}) => {
	await gotoFrontendDemo(page);
	await expect(page.getByRole("heading", {name: "Field validation"})).toBeVisible();
	await expect(page.getByRole("button", {name: "Submit"})).toBeVisible();
	await expect(page.locator("#error-banner")).toBeHidden();
});

test("the browser blocks a quantity out of range, before any request", async ({page}) => {
	await gotoFrontendDemo(page);
	const sent = posts(page);
	await page.getByLabel("Name", {exact: true}).fill("Ada");
	await page.getByLabel("Quantity").fill("11"); // max=10
	await page.getByLabel("From").fill("2026-12-24");
	await page.getByLabel("To").fill("2026-12-26");
	await page.getByRole("button", {name: "Submit"}).click();
	await expect(page.locator("#frontend-demo-quantity:user-invalid")).toHaveCount(1);
	expect(await page.getByLabel("Quantity").evaluate((e: HTMLInputElement) => e.validity.rangeOverflow)).toBe(true);
	expect(sent).toEqual([]);
});

test("the browser blocks a missing date, before any request", async ({page}) => {
	await gotoFrontendDemo(page);
	const sent = posts(page);
	await page.getByLabel("Name", {exact: true}).fill("Ada");
	await page.getByLabel("Quantity").fill("3");
	await page.getByLabel("From").fill("2026-12-24");
	await page.getByRole("button", {name: "Submit"}).click();
	expect(await page.getByLabel("To").evaluate((e: HTMLInputElement) => e.validity.valueMissing)).toBe(true);
	expect(sent).toEqual([]);
});

test("a blank name passes the browser and shows the server's verdict at the field", async ({page}) => {
	await gotoFrontendDemo(page);
	await page.getByLabel("Name", {exact: true}).fill("   "); // passes `required`; only the server knows it is blank
	await page.getByLabel("Quantity").fill("3");
	await page.getByLabel("From").fill("2026-12-24");
	await page.getByLabel("To").fill("2026-12-26");
	await Promise.all([
		page.waitForResponse((r) => r.request().method() === "POST" && r.status() === 400),
		page.getByRole("button", {name: "Submit"}).click(),
	]);
	await expect.poll(() => validationMessage(page, "Name")).toBe("must not be blank");
	await expect(page.locator("#frontend-demo-name:user-invalid")).toHaveCount(1);
	await expect(page.getByLabel("Name", {exact: true})).toHaveValue("   ");
	await expect(page.locator("#error-banner")).toBeHidden();
	await page.getByLabel("Name", {exact: true}).fill("Ada"); // the next edit clears the server's message
	expect(await validationMessage(page, "Name")).toBe("");
});

test("the server checks a range too: a page without the browser's check gets the server's verdict", async ({page}) => {
	await gotoFrontendDemo(page);
	// As a stale page or a script would: the browser no longer knows the maximum.
	await page.getByLabel("Quantity").evaluate((e: HTMLInputElement) => e.removeAttribute("max"));
	await page.getByLabel("Name", {exact: true}).fill("Ada");
	await page.getByLabel("Quantity").fill("11");
	await page.getByLabel("From").fill("2026-12-24");
	await page.getByLabel("To").fill("2026-12-26");
	await Promise.all([
		page.waitForResponse((r) => r.request().method() === "POST" && r.status() === 400),
		page.getByRole("button", {name: "Submit"}).click(),
	]);
	await expect.poll(() => validationMessage(page, "Quantity")).toBe("must be less than or equal to 10");
	await expect(page.getByLabel("Quantity")).toHaveValue("11");
	expect(await validationMessage(page, "Name")).toBe("");
});
