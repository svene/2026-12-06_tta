// PROTOTYPE (throwaway, map #22 ticket #24 "Catch-up on reopen"). Not production code.
// Run: node prototypes/sse-catch-up/server.mjs   then open http://localhost:8040
// State lives in memory: `version` is the number of orders (the database), `buffer` the events a
// replaying server still remembers (lost on a restart).
import { createServer } from "node:http";
import { readFileSync } from "node:fs";

const dir = new URL(".", import.meta.url);
let version = 0;          // the orders in the database: survives a restart
let lastId = 0;           // id of the newest event sent
let buffer = [];          // [{id}] the events a replaying server can send again; a restart empties it
let outageUntil = 0;      // while Date.now() < outageUntil the server is down
let outage503 = false;    // down = connection refused (false) or HTTP 503 (true)
let restarting = false;   // during a restart, orders wait in Kafka (pending) until the server is up again
let pending = 0;
const clients = new Set(); // open event streams
const log = [];

// The page on 8040; each variant on its own port, so the browser's limit of 6 connections per host
// does not make one variant wait behind another.
const PORTS = [8040, 8041, 8042, 8043, 8044, 8045];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const down = () => Date.now() < outageUntil;
const note = (s) => { log.push(`${new Date().toISOString().slice(17, 23)} ${s}`); if (log.length > 40) log.shift(); };

function write(c, id) {
  c.res.write(`id: ${id}\n` + (c.named ? `event: OrderReceived\ndata: ${id}\n\n` : `data: OrderReceived\n\n`));
}

function broadcast() {
  const id = ++lastId;
  buffer.push({ id });
  if (buffer.length > 100) buffer.shift();
  for (const c of clients) write(c, id);
}

function dropAll() { for (const c of clients) c.res.socket?.destroy(); clients.clear(); }

const handler = async (req, res) => {
  res.setHeader("access-control-allow-origin", "*");
  res.setHeader("access-control-allow-headers", "*");
  if (req.method === "OPTIONS") return res.writeHead(204).end();
  const url = new URL(req.url, "http://x");
  const p = url.pathname;
  if (p === "/") return send(res, "text/html", readFileSync(new URL("index.html", dir)));
  if (p === "/htmx.js" || p === "/hx-sse.js") return send(res, "text/javascript", readFileSync(new URL(p.slice(1), dir)));

  // Controls. They are served even while the server is "down": they stand for the database and the
  // Kafka consumer, which keep working while the page's channel is gone.
  if (p === "/state") return send(res, "application/json", JSON.stringify({ version, lastId, buffered: buffer.length, clients: clients.size, down: down(), log }));
  if (p === "/add" && req.method === "POST") { version++; note(`order ${version} received, sent to ${down() ? 0 : clients.size} open channels`); if (restarting) pending++; else broadcast(); return send(res, "text/plain", String(version)); }
  if (p === "/drop" && req.method === "POST") { note(`dropped ${clients.size} channels (network blip)`); dropAll(); return send(res, "text/plain", "ok"); }
  if (p === "/outage" && req.method === "POST") {
    const ms = +url.searchParams.get("ms");
    outage503 = url.searchParams.get("mode") === "503";
    outageUntil = Date.now() + ms;
    if (url.searchParams.get("restart") === "1") {
      // A new process: the buffer and the id counter start from scratch. On startup the Kafka consumer
      // reads the orders that arrived meanwhile and broadcasts them, before any page has reconnected.
      buffer = []; lastId = 0; restarting = true;
      setTimeout(() => { restarting = false; note(`server up: consumer catches up on ${pending} orders`); while (pending) { pending--; broadcast(); } }, ms);
      note(`server restarts: down ${ms} ms, replay buffer and event ids lost`);
    }
    else note(`server down ${ms} ms (${outage503 ? "answers 503" : "refuses connections"})`);
    dropAll();
    return send(res, "text/plain", "ok");
  }
  if (p === "/reset" && req.method === "POST") { version = 0; lastId = 0; buffer = []; outageUntil = 0; pending = 0; restarting = false; log.length = 0; dropAll(); return send(res, "text/plain", "ok"); }

  // The app. While down it refuses the connection, or answers 503.
  if (down()) {
    if (outage503) return res.writeHead(503, { "content-type": "text/plain" }).end("down");
    return req.socket.destroy();
  }

  if (p === "/events") {
    // ?named=1: "event: OrderReceived" (hx-sse fires named events); else "data: OrderReceived" like the Scaffolder's UiEventsSSE.
    // ?replay=1: on a reconnect, sends again the events after Last-Event-ID, if it still has them.
    // ?delay=ms: the stream opens late (a slow first connect after page load).
    const delay = +(url.searchParams.get("delay") || 0);
    if (delay) await sleep(delay);
    res.writeHead(200, { "content-type": "text/event-stream", "cache-control": "no-cache" });
    res.write("retry: 1000\n\n"); // EventSource waits 1 s before it reconnects (browser default about 3 s)
    const c = { res, named: url.searchParams.get("named") === "1", who: url.searchParams.get("who") };
    if (url.searchParams.get("replay") === "1") {
      const last = +(req.headers["last-event-id"] || 0);
      if (req.headers["last-event-id"] !== undefined && last < lastId) {
        const missed = buffer.filter((e) => e.id > last);
        const complete = missed.length === lastId - last;
        for (const e of missed) write(c, e.id);
        note(`${c.who}: reconnect after id ${last}: replayed ${missed.length}${complete ? "" : `, ${lastId - last - missed.length} no longer in the buffer`}`);
      }
    }
    // A replaying server tells a new stream the newest id, so that a page which has seen no event yet
    // still sends Last-Event-ID when it reconnects (an "id:" line without data sets it, fires nothing).
    if (url.searchParams.get("replay") === "1") res.write(`id: ${lastId}\n\n`);
    clients.add(c);
    req.on("close", () => clients.delete(c));
    return;
  }
  if (p === "/list") {
    // A component's fetch: reads the database, then takes 100..200 ms.
    const seen = version;
    await sleep(100 + Math.random() * 100);
    const what = url.searchParams.get("what");
    return send(res, "text/html", `<span class="v" data-v="${seen}">${what === "count" ? `${seen} open` : `orders 1..${seen}`}</span>`);
  }
  res.writeHead(404).end();
};
for (const port of PORTS) createServer(handler).listen(port);
console.log("PROTOTYPE SSE catch-up: http://localhost:8040");

function send(res, type, body) { res.writeHead(200, { "content-type": type, "cache-control": "no-store" }).end(body); }
