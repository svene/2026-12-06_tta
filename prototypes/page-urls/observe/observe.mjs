// PROTOTYPE #19: drives a boosted / unboosted Menu and history in Chromium and prints what htmx sends and swaps.
// usage: node observe.mjs <baseURL> <label>   (resolves playwright from PW_DIR/node_modules)
import {createRequire} from "node:module";
const require = createRequire(process.env.PW_DIR + "/");
const {chromium} = require("playwright-core");

const [base, label] = process.argv.slice(2);
const browser = await chromium.launch();
const page = await browser.newPage();
const log = [];
page.on("console", (m) => { if (["error", "warning"].includes(m.type())) log.push(`  console.${m.type()}: ${m.text()}`); });
page.on("pageerror", (e) => log.push(`  pageerror: ${e.message}`));
page.on("request", async (r) => {
	if (!["document", "fetch", "xhr"].includes(r.resourceType())) return;
	const h = await r.allHeaders();
	const pick = ["hx-request", "hx-boosted", "hx-request-type", "hx-history-restore-request", "hx-target"]
		.filter((k) => h[k] !== undefined).map((k) => `${k}=${h[k]}`).join(" ");
	log.push(`  ${r.resourceType().padEnd(8)} ${r.method()} ${new URL(r.url()).pathname} ${pick}`);
});
page.on("framenavigated", (f) => { if (f === page.mainFrame()) log.push(`  [framenavigated ${new URL(f.url()).pathname}]`); });
await page.addInitScript(() => {
	const w = window;
	w.__events = [];
	w.__docLoad = Number(sessionStorage.getItem("docLoads") ?? 0) + 1;
	sessionStorage.setItem("docLoads", String(w.__docLoad));
	for (const e of ["htmx:before:swap", "htmx:after:history:push", "htmx:after:history:replace", "htmx:before:history:restore", "htmx:after:swap"]) {
		document.addEventListener(e, (ev) => {
			const ctx = ev.detail?.ctx;
			const tgt = ctx?.target ? (ctx.target.tagName.toLowerCase() + (ctx.target.id ? "#" + ctx.target.id : "")) : "";
			w.__events.push(`${e} @${location.pathname}${tgt ? " target=" + tgt : ""}${ctx?.request ? " req=" + ctx.request.action : ""}${ctx?.swap ? " swap=" + ctx.swap : ""}`);
		}, true);
	}
});

async function snap(step) {
	await page.waitForTimeout(800);
	const s = await page.evaluate(() => {
		const w = window;
		const app = document.querySelector("#app");
		return {
			url: location.pathname,
			title: document.title,
			docLoad: w.__docLoad,
			headRuns: w.__headRuns, bodyRuns: w.__bodyRuns, bundleRuns: w.__bundleRuns, fills: w.__fills,
			htmxScripts: document.querySelectorAll("script[src*=htmx]").length,
			app: app ? `data-page=${app.getAttribute("data-page")} | ` + app.innerText.replace(/\s+/g, " ").slice(0, 90) : "(no #app) " + document.body.innerText.replace(/\s+/g, " ").slice(0, 90),
			bodyHasNav: !!document.querySelector("body nav"), navCount: document.querySelectorAll("nav").length,
			events: w.__events.splice(0),
		};
	});
	console.log(`\n== ${label} :: ${step}`);
	console.log(log.splice(0).join("\n"));
	console.log(JSON.stringify(s, null, 1));
}

await page.goto(base + "/");
await snap("goto /");
await page.getByRole("link", {name: "Frontend demo"}).click();
await snap("click Menu 'Frontend demo'");
await page.getByRole("link", {name: "Restaurant"}).click();
await snap("click Menu 'Restaurant'");
await page.goBack();
await snap("back");
await page.goForward();
await snap("forward");
await page.goBack();
await snap("back again");
await page.reload();
await snap("reload");
await page.goto(base + "/frontend-demo");
await snap("direct load /frontend-demo");
await page.getByRole("link", {name: "Restaurant"}).click();
await snap("click Menu 'Restaurant'");
await page.goBack();
await snap("back (to an entry loaded as a document)");
if (process.env.RESERVE) {
	// After boosted navigation: an Action still works (extensions alive, form processed).
	await page.getByRole("link", {name: "Frontend demo"}).click();
	await page.waitForTimeout(500);
	await page.getByRole("link", {name: "Restaurant"}).click();
	await page.getByLabel("Name").fill("Proto19");
	await page.getByLabel("Persons").fill("2");
	await page.getByRole("button", {name: "Reserve table"}).click();
	await snap("boosted to Restaurant, then reserve 'Proto19'");
}
await browser.close();
