// PROTOTYPE (throwaway, map #22 ticket #30 "Load: fetches per burst, debounce or not"). Not production code.
// Run: node prototypes/burst-load/server.mjs   then open http://localhost:8030
// `version` is the server's newest list state. Each open page fetches from its own port, so the
// browser's limit of 6 connections per host does not make one page wait behind another.
import { createServer } from "node:http";
import { readFileSync } from "node:fs";

const dir = new URL(".", import.meta.url);
const PAGES = 40;
let version = 0;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const handler = async (req, res) => {
  res.setHeader("access-control-allow-origin", "*");
  res.setHeader("access-control-allow-headers", "*");
  if (req.method === "OPTIONS") return res.writeHead(204).end();
  const url = new URL(req.url, "http://x");
  if (url.pathname === "/") return send(res, "text/html", readFileSync(new URL("index.html", dir)));
  if (url.pathname === "/htmx.js") return send(res, "text/javascript", readFileSync(new URL("htmx.js", dir)));
  if (url.pathname === "/bump" && req.method === "POST") { version++; return send(res, "text/plain", String(version)); }
  if (url.pathname === "/reset" && req.method === "POST") { version = 0; return send(res, "text/plain", "0"); }
  if (url.pathname === "/list") {
    // The query reads the state when it starts, then takes min..max ms.
    const seen = version;
    const min = +url.searchParams.get("min"), max = +url.searchParams.get("max");
    await sleep(min + Math.random() * (max - min));
    return send(res, "text/html", `<span class="v" data-v="${seen}">v${seen}</span>`);
  }
  res.writeHead(404).end();
};
createServer(handler).listen(8030);
for (let i = 0; i < PAGES; i++) createServer(handler).listen(8100 + i);
console.log("PROTOTYPE burst load: http://localhost:8030");

function send(res, type, body) { res.writeHead(200, { "content-type": type, "cache-control": "no-store" }).end(body); }
