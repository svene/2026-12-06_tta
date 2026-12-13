// PROTOTYPE check (throwaway, #25). Start the app first:
//   java -Dquarkus.http.port=8092 -jar target/quarkus-app/quarkus-run.jar
//   NODE_PATH=<a node_modules with playwright> CHROME=<chrome binary> node check.mjs
import { createRequire } from "node:module";
const { chromium } = createRequire(import.meta.url)("playwright");
const base = process.env.BASE ?? "http://localhost:8092";
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const browser = await chromium.launch(process.env.CHROME ? { executablePath: process.env.CHROME } : {});
const page = await browser.newPage();
page.on("pageerror", (e) => console.log("PAGE ERROR", e.message));
for (const path of (process.env.PATHS ?? "/,/?shim").split(",")) {
console.log(`##### ${path}`);
await page.goto(base + path);
for (const [id, wait] of [["TRAILING", 7500], ["LENGTH", 7500], ["EAGER", 7500], ["BEAT", 10500]]) {
  await page.evaluate(() => (events.length = 0));
  await page.click(`#${id} button`);
  await sleep(wait);
  console.log(`=== ${id}\n` + (await page.evaluate(() => events)).join("\n"));
  console.log(`output: ${(await page.textContent(`#${id} output`)).trim()}`);
}
console.log("comp4711:", await page.textContent("#comp4711"), "| comp42:", await page.textContent("#comp42"));
}
await browser.close();
