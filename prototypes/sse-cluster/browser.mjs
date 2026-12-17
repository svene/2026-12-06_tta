// One real page per route, held open: how often the channel opens, and whether a UI event still arrives after a silence.
//   PLAYWRIGHT=<dir of playwright-core> node browser.mjs <silence in s> <name>=<host:port>,<hostname> ...
// The event is a reservation posted to the first route of each variant (the name up to its first dash).
import http from "node:http";
const {chromium} = (await import(process.env.PLAYWRIGHT + "/index.mjs"));
const [silence, ...args] = process.argv.slice(2);
const routes = args.map((a) => { const [name, rest] = a.split("="); const [address, host] = rest.split(","); return {name, address, host, variant: name.split("-")[0]}; });
const browser = await chromium.launch({executablePath: process.env.CHROMIUM, args: [`--host-resolver-rules=${routes.map((r) => `MAP ${r.host} ${r.address}`).join(",")}`]});
for (const r of routes) {
	r.page = await (await browser.newContext()).newPage();
	r.requests = 0;
	r.page.on("request", (q) => { if (q.url().endsWith("/ui-events")) r.requests++; });
	await r.page.addInitScript(() => {
		window.seen = [];
		const t0 = Date.now();
		for (const e of ["ChannelOpened", "ReservationAccepted", "ReservationConfirmed"])
			addEventListener("DOMContentLoaded", () => document.body.addEventListener(e, () => seen.push([e, Math.round((Date.now() - t0) / 1000)])));
	});
	r.status = (await r.page.goto(`http://${r.host}/`)).status();
}
await new Promise((f) => setTimeout(f, silence * 1000));
for (const variant of new Set(routes.map((r) => r.variant))) {
	const r = routes.find((x) => x.variant === variant);
	const [hostname, port] = r.address.split(":");
	http.request({hostname, port, path: "/reservations", method: "POST", headers: {Host: r.host, "Content-Type": "application/x-www-form-urlencoded", "Content-Length": 18}}, (res) => res.resume()).end("name=Bob&persons=2");
}
await new Promise((f) => setTimeout(f, 8000));
const table = {};
for (const r of routes) {
	const seen = await r.page.evaluate(() => seen);
	const opened = seen.filter(([e]) => e === "ChannelOpened").map(([, t]) => t);
	table[r.name] = {page: r.status, requests: r.requests, "opened at s": opened.slice(0, 12).join(" ") || "never", events: seen.filter(([e]) => e !== "ChannelOpened").map(([e, t]) => `${e}@${t}`).join(" ") || "none"};
}
console.table(table);
if (process.env.HOLD) await new Promise((f) => setTimeout(f, process.env.HOLD * 1000));
await browser.close();
