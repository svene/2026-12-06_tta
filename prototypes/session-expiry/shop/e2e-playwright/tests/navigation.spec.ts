import {expect, test} from "@playwright/test";

// Navigation in the htmx-hono shell: index.html is the one URL; a menu link swaps #app for another page and keeps the
// URL, since no page has its own. Uses the menu of index.html: adapt it when its pages change.

test("a menu link swaps the page in place and keeps the URL", async ({page}) => {
	await page.goto("/");
	await expect(page.getByRole("heading", {name: "Restaurant"})).toBeVisible();
	await page.evaluate(() => ((window as any).__sameDocument = true));
	await Promise.all([
		page.waitForResponse((r) => /\/uiroute\/FrontendDemoPage(\?|$)/.test(r.url())),
		page.getByRole("link", {name: "Frontend demo"}).click(),
	]);
	await expect(page.getByRole("heading", {name: "Frontend demo"})).toBeVisible();
	await expect(page.getByRole("heading", {name: "Restaurant"})).toHaveCount(0);
	expect(new URL(page.url()).pathname).toBe("/");
	expect(await page.evaluate(() => (window as any).__sameDocument === true)).toBe(true);
	await page.getByRole("link", {name: "Restaurant"}).click();
	await expect(page.getByRole("heading", {name: "Restaurant"})).toBeVisible();
	expect(new URL(page.url()).pathname).toBe("/");
});
