import {expect, Page, test} from "@playwright/test";

// The error banner on the Frontend demo page, from the frontenddemo slice: the Fail button's Action calls a Handler
// method that throws, the global mapper answers 500, and the page shows it in #error-banner and swaps nothing.
// Delete this spec with feature.frontenddemo.

// index.html loads the Restaurant page; the menu link swaps #app for the Frontend demo page, whose FrontendDemoPage
// arrives with a load-triggered GET /uiroute/FrontendDemoPage.
async function gotoFrontendDemo(page: Page) {
	await page.goto("/");
	await expect(page.getByRole("heading", {name: "Restaurant"})).toBeVisible();
	await page.getByRole("link", {name: "Frontend demo"}).click();
	await expect(page.getByRole("heading", {name: "Frontend demo"})).toBeVisible();
}

test("a failing Action shows the banner and keeps the page", async ({page}) => {
	await gotoFrontendDemo(page);
	await expect(page.locator("#error-banner")).toBeHidden();
	await Promise.all([
		page.waitForResponse((r) => r.request().method() === "POST" && r.status() === 500),
		page.getByRole("button", {name: "Fail"}).click(),
	]);
	await expect(page.locator("#error-banner")).toHaveText("Server error (500). Please try again.");
	await expect(page.getByRole("heading", {name: "Frontend demo"})).toBeVisible();
	await expect(page.getByRole("button", {name: "Submit"})).toBeVisible();
});
