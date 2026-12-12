// PROTOTYPE (throwaway, map #22 ticket #23 "hx-sync under a burst"). Not production code.
// Run: node prototypes/hx-sync-burst/server.mjs   then open http://localhost:8023
// State lives in memory: `version` is the server's newest list state.
import { createServer } from "node:http";
import { readFileSync } from "node:fs";

const dir = new URL(".", import.meta.url);
let version = 0;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// Each list fetches from its own port, so the browser's limit of 6 connections per host
// does not make one list wait behind another.
const PORTS = [8023, 8024, 8025, 8026, 8027, 8028];
const handler = async (req, res) => {
  res.setHeader("access-control-allow-origin", "*");
  res.setHeader("access-control-allow-headers", "*");
  if (req.method === "OPTIONS") return res.writeHead(204).end();
  const url = new URL(req.url, "http://x");
  if (url.pathname === "/") return send(res, "text/html", readFileSync(new URL("index.html", dir)));
  if (url.pathname === "/htmx.js") return send(res, "text/javascript", readFileSync(new URL("htmx.js", dir)));
  if (url.pathname === "/bump" && req.method === "POST") { version++; return send(res, "text/plain", String(version)); }
  if (url.pathname === "/reset" && req.method === "POST") { version = 0; return send(res, "text/plain", "0"); }
  if (url.pathname === "/version") return send(res, "text/plain", String(version));
  if (url.pathname === "/list") {
    // The query reads the state when it starts, then takes min..max ms (a slow query or a slow network).
    const seen = version;
    const min = +url.searchParams.get("min"), max = +url.searchParams.get("max");
    await sleep(min + Math.random() * (max - min));
    return send(res, "text/html", `<span class="v" data-v="${seen}">list at version ${seen}</span>`);
  }
  res.writeHead(404).end();
};
for (const port of PORTS) createServer(handler).listen(port);
console.log("PROTOTYPE hx-sync burst: http://localhost:8023");

function send(res, type, body) { res.writeHead(200, { "content-type": type, "cache-control": "no-store" }).end(body); }
