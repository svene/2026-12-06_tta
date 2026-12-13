// PROTOTYPE (throwaway, map #22 ticket #39 "UI event with an id"). Not production code.
// Run: node prototypes/sse-event-id/server.mjs   then open http://localhost:8050/?v=sseid (or json, bridge, ext)
// htmx 4.0.2 and its rewritten hx-sse extension (dist/ext/hx-sse.js), copied unchanged.
import { createServer } from "node:http";
import { readFileSync } from "node:fs";

const dir = new URL(".", import.meta.url);
const clients = new Set();         // {res, v}
const fetches = {};                // "v:id" -> number of fetches of that component
const lastEventIds = [];           // Last-Event-ID headers the channel received, per opening

// How each variant puts the id on the wire.
//  sseid : the SSE id field (`id: 4711`) and data "x"; the component filters on detail.id
//  json  : `data: {"id":"4711"}`; the component filters on JSON.parse(detail.data).id
//  bridge, ext: same wire as json; a page listener (bridge) or the extension hx-ui-events.js (ext) re-fires the UI event on body with the parsed data as detail
function frame(v, event, id) {
  if (v === "sseid") return (id ? `id: ${id}\n` : "") + `event: ${event}\ndata: x\n\n`;
  return `event: ${event}\ndata: ${id ? JSON.stringify({ id }) : "{}"}\n\n`;
}

const send = (res, type, body) => res.writeHead(200, { "content-type": type }).end(body);

createServer((req, res) => {
  const url = new URL(req.url, "http://x");
  const p = url.pathname;
  const v = url.searchParams.get("v");
  if (p === "/") return send(res, "text/html", readFileSync(new URL("index.html", dir)));
  if (["/htmx.js", "/hx-sse.js", "/hx-ui-events.js"].includes(p)) return send(res, "text/javascript", readFileSync(new URL(p.slice(1), dir)));
  if (p === "/ui-events") {
    lastEventIds.push({ v, lastEventId: req.headers["last-event-id"] ?? null });
    res.writeHead(200, { "content-type": "text/event-stream", "cache-control": "no-cache" });
    res.write(": open\n\n");
    const c = { res, v };
    clients.add(c);
    req.on("close", () => clients.delete(c));
    return;
  }
  if (p.startsWith("/order/")) {
    const id = p.slice("/order/".length);
    const k = `${v}:${id}`;
    fetches[k] = (fetches[k] ?? 0) + 1;
    return send(res, "text/html", `order ${id}, fetch ${fetches[k]}`);
  }
  // Controls
  if (p === "/emit") {
    const event = url.searchParams.get("event") ?? "OrderChanged";
    const id = url.searchParams.get("id");
    const raw = url.searchParams.get("raw"); // send this data line as is (the Scaffolder today: a bare name)
    for (const c of clients) {
      if (c.v !== v) continue;
      c.res.write(raw != null ? `event: ${event}\ndata: ${raw}\n\n` : frame(c.v, event, id));
    }
    return send(res, "text/plain", "ok");
  }
  if (p === "/drop") { for (const c of clients) c.res.socket?.destroy(); clients.clear(); return send(res, "text/plain", "ok"); }
  if (p === "/stats") return send(res, "application/json", JSON.stringify({ fetches, lastEventIds }));
  if (p === "/reset") { for (const k in fetches) delete fetches[k]; lastEventIds.length = 0; return send(res, "text/plain", "ok"); }
  res.writeHead(404).end();
}).listen(8050, () => console.log("http://localhost:8050/?v=sseid | json | bridge | ext"));
