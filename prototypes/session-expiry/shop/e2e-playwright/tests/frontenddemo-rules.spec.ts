import {expect, Page, test} from "@playwright/test";

// Rules across fields and Business rules on the Frontend demo page, from the frontenddemo slice: "to after from" is
// checked on the server only (400 at `to`); the name "taken" is in use, which the Handler decides (409 at `name`); a
// success shows the notice and an empty form, and stores nothing. Delete this spec with feature.frontenddemo.

// Component routes live under /uiroute/{name}; anchored, so FrontendDemoForm would not match a longer name.
const uiroute = (name: string) => new RegExp(`/uiroute/${name}(\\?|$)`);

// index.html loads the Restaurant page; the menu link swaps #app for the Frontend demo page, whose FrontendDemoPage
// arrives with a load-triggered GET /uiroute/FrontendDemoPage.
async function gotoFrontendDemo(page: Page) {
	await page.goto("/");
	await expect(page.getByRole("heading", {name: "Restaurant"})).toBeVisible();
	await page.getByRole("link", {name: "Frontend demo"}).click();
	await expect(page.getByRole("heading", {name: "Frontend demo"})).toBeVisible();
}

async function fill(page: Page, name: string, quantity: string, from: string, to: string) {
	await page.getByLabel("Name", {exact: true}).fill(name);
	await page.getByLabel("Quantity").fill(quantity);
	await page.getByLabel("From").fill(from);
	await page.getByLabel("To").fill(to);
}

async function validationMessage(page: Page, label: string): Promise<string> {
	return page.getByLabel(label, {exact: true}).evaluate((e: HTMLInputElement) => e.validationMessage);
}

test("to not after from passes the browser; the server answers 400 at to", async ({page}) => {
	await gotoFrontendDemo(page);
	await fill(page, "Ada", "3", "2026-12-24", "2026-12-24");
	await Promise.all([
		page.waitForResponse((r) => r.request().method() === "POST" && r.status() === 400),
		page.getByRole("button", {name: "Submit"}).click(),
	]);
	await expect.poll(() => validationMessage(page, "To")).toBe("must be after from");
	expect(await validationMessage(page, "From")).toBe("");
	await expect(page.getByLabel("To")).toHaveValue("2026-12-24");
	await expect(page.locator("#error-banner")).toBeHidden();
});

test("a taken name is a Business rule: the server answers 409 at name", async ({page}) => {
	await gotoFrontendDemo(page);
	await fill(page, "taken", "3", "2026-12-24", "2026-12-26");
	await Promise.all([
		page.waitForResponse((r) => r.request().method() === "POST" && r.status() === 409),
		page.getByRole("button", {name: "Submit"}).click(),
	]);
	await expect.poll(() => validationMessage(page, "Name")).toBe("is already taken");
	await expect(page.getByLabel("Name", {exact: true})).toHaveValue("taken");
	await expect(page.locator("#error-banner")).toBeHidden();
});

test("a success shows the notice and an empty form", async ({page}) => {
	await gotoFrontendDemo(page);
	await expect(page.getByRole("status")).toHaveCount(0);
	await fill(page, "Ada", "3", "2026-12-24", "2026-12-26");
	await Promise.all([
		page.waitForResponse((r) => uiroute("FrontendDemoForm").test(r.url())),
		page.waitForResponse((r) => uiroute("FrontendDemoNotice").test(r.url())),
		page.getByRole("button", {name: "Submit"}).click(),
	]);
	await expect(page.getByRole("status")).toHaveText("Submitted. Nothing was stored.");
	await expect(page.getByLabel("Name", {exact: true})).toHaveValue("");
	await expect(page.getByLabel("Quantity")).toHaveValue("");
	await expect(page.getByLabel("From")).toHaveValue("");
	await expect(page.getByLabel("To")).toHaveValue("");
	await expect(page.locator("#error-banner")).toBeHidden();
});
