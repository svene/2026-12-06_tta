// node load.mjs <host> <stop-file>: page, fragment, JSON and form error requests until the file appears; prints what was not as expected.
import https from "node:https"; import {existsSync} from "node:fs";
const [host, stop] = process.argv.slice(2);
const agent = new https.Agent({keepAlive: true, rejectUnauthorized: false, servername: host});
const kinds = {
 page: ["GET", "/tables", {Accept: "text/html"}, 200], fragment: ["GET", "/uiroute/KitchenOrders", {Accept: "text/html", "HX-Request": "true"}, 200],
 json: ["GET", "/tables", {Accept: "application/json"}, 200], form: ["POST", "/reservations", {Accept: "text/html, application/problem+json", "HX-Request": "true", "Content-Type": "application/x-www-form-urlencoded", "Accept-Language": "de"}, 400],
};
const seen = {}, bad = []; let max = 0; const t0 = Date.now();
const one = (kind) => new Promise((done) => { const [method, path, headers, want] = kinds[kind]; const t = Date.now();
 const r = https.request({host: "127.0.0.1", port: 18443, method, path, headers: {Host: host, ...headers}, agent, timeout: 10000}, (res) => { let b = ""; res.on("data", (d) => b += d); res.on("end", () => {
  max = Math.max(max, Date.now() - t); let k = `${kind} ${res.statusCode}`; if (kind === "form" && res.statusCode === 400 && !b.includes("darf nicht leer")) k += " no-text"; seen[k] = (seen[k] ?? 0) + 1; if (res.statusCode !== want) bad.push(`${Date.now() - t0}ms ${k}`); done(); }); res.on("error", (e) => { bad.push(`${Date.now() - t0}ms ${kind} ${e.code}`); done(); }); });
 r.on("error", (e) => { bad.push(`${Date.now() - t0}ms ${kind} ${e.code}`); done(); }); r.end(method === "POST" ? "name=&persons=2" : undefined); });
const worker = async (kind) => { while (!existsSync(stop)) { await one(kind); await new Promise((r) => setTimeout(r, 25)); } };
await Promise.all(Object.keys(kinds).flatMap((k) => [worker(k), worker(k), worker(k)]));
console.log(host, JSON.stringify(seen), `slowest ${max} ms`, bad.length ? `NOT OK ${bad.length}: ${bad.slice(0, 6).join("; ")} ... ${bad.at(-1)}` : "none lost"); process.exit(0);
