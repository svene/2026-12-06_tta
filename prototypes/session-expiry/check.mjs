// PROTOTYPE check (throwaway, #29). Start the app first:
//   java -Dquarkus.http.port=8091 -jar shop/app-server/target/quarkus-app/quarkus-run.jar
//   NODE_PATH=<a node_modules with playwright> CHROME=<chrome binary> node check.mjs
import { createRequire } from "node:module";
const { chromium } = createRequire(import.meta.url)("playwright");
const base = "http://localhost:8091";
const MODE = process.env.MODE ?? "drop"; // drop: the stream ends after expiry; click: a component asks after expiry
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const stats = async () => (await fetch(base + "/proto/stats")).text();

const browser = await chromium.launch(process.env.CHROME ? { executablePath: process.env.CHROME } : {});
const page = await browser.newPage();
const reqs = [];
page.on("request", (r) => reqs.push(`${r.method()} ${new URL(r.url()).pathname}`));
page.on("response", (r) => { const p = new URL(r.url()).pathname; if (!p.startsWith("/js") && !p.startsWith("/proto")) reqs.push(`  -> ${r.status()} ${p} ${r.headers()["content-type"] ?? ""}`); });
await page.goto(base + "/sse.html");
await page.click("#login");
await page.waitForURL("**/sse.html");
console.log("logged in, at", page.url(), await stats());
await sleep(3000);
reqs.length = 0;
console.log("t=3s", await stats());

await sleep(27000);
console.log("t=30s (session expired at about 20 s)", await stats(), "last tick shown:", await page.textContent("#tick"));
const evts = async () => { try { return (await page.evaluate(() => window.events ?? [])).slice(-25).join("\n"); } catch { return "(page gone)"; } };
if (MODE === "click") {
  await page.evaluate(() => htmx.ajax("GET", "/fragment", { source: "#comp", target: "#comp" }));
  console.log("a component asked (htmx.ajax GET /fragment)");
} else {
  await fetch(base + "/proto/drop", { method: "POST" });
  console.log("dropped the stream");
}
await sleep(10000);
console.log("page now at", page.url());
if (page.url().includes("/login.html")) {
  await page.click("#login"); await page.waitForLoadState("load"); await sleep(1500);
  console.log("logged in again, page at", page.url());
}
console.log("t=40s", await stats());
console.log("requests since t=3s:\n" + reqs.slice(0, 40).join("\n") + (reqs.length > 40 ? `\n… ${reqs.length} in all` : ""));
console.log("page events (last 25):\n" + await evts());
for (const id of ["#comp", "#channel"]) console.log(id + ":", (await page.innerHTML(id).catch(() => "(none)")).slice(0, 120));
await browser.close();
