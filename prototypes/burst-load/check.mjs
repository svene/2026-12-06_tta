// PROTOTYPE check (throwaway, #30). Needs the server running and Playwright:
//   NODE_PATH=<a node_modules with playwright> CHROME=<chrome binary> node prototypes/burst-load/check.mjs [pages]
import { createRequire } from "node:module";
const { chromium } = createRequire(import.meta.url)("playwright");
const browser = await chromium.launch(process.env.CHROME ? { executablePath: process.env.CHROME } : {});
const page = await browser.newPage();
page.on("pageerror", (e) => console.log("pageerror:", e.message));
await page.goto("http://localhost:8030/");
const rows = await page.evaluate((P) => runAll(P), +(process.argv[2] ?? 30));
console.table(rows);
await browser.close();
