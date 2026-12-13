import {createRequire} from "node:module"; const {chromium} = createRequire(process.env.NODE_PATH + "/")("playwright");
const [htmxBase, frontBase, q1, q2] = process.argv.slice(2);
const browser = await chromium.launch({executablePath: process.env.CHROME});
async function run(label, url, active) {
  const page = await browser.newPage();
  const errs = []; page.on("console", m => { if (m.type() === "error") errs.push(m.text().slice(0, 110)); });
  await page.addInitScript(() => {
    window.__lags = [];
    new MutationObserver(() => {
      const li = document.querySelectorAll("#push li"); const last = li[li.length - 1];
      const m = last?.textContent.match(/@(\d+)/); if (m && m[1] !== window.__lastTs) { window.__lastTs = m[1]; __lags.push(Date.now() - Number(m[1])); }
    }).observe(document, {subtree: true, childList: true});
  });
  await page.goto(url);
  await page.waitForTimeout(4000);
  const r = await page.evaluate(() => ({items: document.querySelectorAll("#push li").length, lags: __lags, a: a.textContent.trim().slice(0, 20), b: b.textContent.trim().slice(0, 20),
    banner: document.getElementById("error-banner").hidden ? "hidden" : "shown", events: __log.map(e => e.e.replace("htmx:", "")).reduce((m, e) => (m[e] = (m[e] ?? 0) + 1, m), {})}));
  console.log(label, JSON.stringify(r), "errors:", errs.length, errs[0] ?? "");
  const before = await (await fetch(active)).text();
  await page.close();
  await new Promise(r => setTimeout(r, 800));
  console.log("   upstream streams open: before close", before, "after close", await (await fetch(active)).text());
}
for (const q of ["?count=100", "?count=100&bad=3"]) {
  await run("htmx+hono " + q, `${htmxBase}/push-probe.html` + q, htmxBase + "/push/active");
  await run("in front  " + q, `${frontBase}/push-probe${q}`, frontBase.replace("3292", "8292") + "/push/active");
}
await browser.close();
