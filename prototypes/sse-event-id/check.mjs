// PROTOTYPE check (throwaway, #39). Needs the server running and Playwright:
//   NODE_PATH=<a node_modules with playwright> node prototypes/sse-event-id/check.mjs
import { createRequire } from "node:module";
const { chromium } = createRequire(import.meta.url)("playwright");

const base = "http://localhost:8050";
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const get = async (p) => (await fetch(base + p)).text();
const stats = async () => JSON.parse(await get("/stats"));

const browser = await chromium.launch(process.env.CHROME ? { executablePath: process.env.CHROME } : {});
for (const v of ["sseid", "json", "bridge", "ext"]) {
  await get("/reset");
  const page = await browser.newPage();
  const errors = [];
  page.on("console", (m) => { if (m.type() === "error" || m.type() === "warning") errors.push(m.text().slice(0, 160)); });
  page.on("pageerror", (e) => errors.push("pageerror: " + e.message.slice(0, 160)));
  await page.goto(`${base}/?v=${v}`);
  await sleep(800);
  const counts = async () => { const f = (await stats()).fetches; return `4711=${f[`${v}:4711`] ?? 0} 4712=${f[`${v}:4712`] ?? 0} list=${f[`${v}:list`] ?? 0}`; };
  const step = async (label, p) => { if (p) await get(p); await sleep(400); console.log(`  ${label.padEnd(34)} ${await counts()}`); };

  console.log(`\n== ${v}`);
  await step("after load");
  await step("OrderChanged 4711", `/emit?v=${v}&id=4711`);
  await step("OrderChanged 4712", `/emit?v=${v}&id=4712`);
  await step("OrderChanged without id", `/emit?v=${v}`);
  await step("OrderReceived bare name as data", `/emit?v=${v}&event=OrderReceived&raw=OrderReceived`);
  await step("OrderChanged, data a bare name", `/emit?v=${v}&raw=OrderChanged`);
  await get("/drop");
  await sleep(1500);
  await step("after reconnect");
  console.log("  events at body:", JSON.stringify(await page.evaluate(() => window.events)));
  console.log("  Last-Event-ID per opening:", JSON.stringify((await stats()).lastEventIds.filter((x) => x.v === v).map((x) => x.lastEventId)));
  console.log("  console errors/warnings:", errors.length ? errors : "none");
  await page.close();
}
await browser.close();
