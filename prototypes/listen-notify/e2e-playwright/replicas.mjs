// The checks of #101: replicas A and B (and C) of the packaged jar, one Postgres, real pages in Chromium.
// Run: ./mvnw package -DskipTests && (cd e2e-playwright && npm ci && node replicas.mjs)
import {chromium} from "@playwright/test";
import {execFileSync, spawn} from "node:child_process";
import {createWriteStream, mkdirSync, readFileSync} from "node:fs";
import net from "node:net";
import path from "node:path";

const root = path.join(import.meta.dirname, "..");
const logs = path.join(root, "target/replicas");
mkdirSync(logs, {recursive: true});
const PG = "tta-listen-notify-pg", PG_PORT = 55432, PROXY_PORT = 55433;
const PORT = {A: 8181, B: 8182, C: 8183};
const base = (r) => `http://localhost:${PORT[r]}`;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const docker = (...a) => execFileSync("docker", a, {encoding: "utf8", stdio: ["pipe", "pipe", "pipe"]}).trim();
const sql = (q) => docker("exec", PG, "psql", "-U", "postgres", "-d", "shop", "-Atc", q);
let failed = 0;
const check = (what, ok, extra = "") => { if (!ok) failed++; console.log(`${ok ? "PASS" : "FAIL"}  ${what}${extra ? "  — " + extra : ""}`); };
const note = (s) => console.log(`      ${s}`);
async function until(f, ms = 30_000) {
	const start = Date.now();
	for (;;) {
		try { if (await f()) return Date.now() - start; } catch { /* not yet */ }
		if (Date.now() - start > ms) return undefined;
		await sleep(20);
	}
}

// ---- Postgres, and a proxy in front of B's listen connection that can fall silent without closing anything
function startPostgres() {
	try { docker("rm", "-f", PG); } catch { /* none */ }
	docker("run", "-d", "--name", PG, "-p", `${PG_PORT}:5432`, "-e", "POSTGRES_PASSWORD=pg", "postgres:18");
}
const pgReady = () => until(() => { docker("exec", PG, "pg_isready", "-h", "127.0.0.1", "-U", "postgres"); return true; }, 60_000);
let frozen = false;
const proxy = net.createServer((client) => {
	const server = net.connect(PG_PORT, "localhost");
	const pipe = (from, to) => {
		from.on("data", (d) => { if (!frozen && !client.lost) to.write(d); else client.lost = true; });
		from.on("close", () => { if (!client.lost || from === client) to.destroy(); });
		from.on("error", () => {});
	};
	pipe(client, server); pipe(server, client);
}).listen(PROXY_PORT);

// ---- replicas
const procs = {};
function start(r, env = {}) {
	const out = createWriteStream(path.join(logs, `${r}.log`), {flags: "a"});
	const p = spawn("java", ["-jar", path.join(root, "app-server/target/quarkus-app/quarkus-run.jar")], {env: {...process.env,
		QUARKUS_HTTP_PORT: String(PORT[r]), QUARKUS_DATASOURCE_JDBC_URL: `jdbc:postgresql://localhost:${PG_PORT}/shop`,
		QUARKUS_DATASOURCE_USERNAME: "shop", QUARKUS_DATASOURCE_PASSWORD: "shop", RESTAURANT_CONFIRM_DELAY: "300ms", ...env}});
	p.stdout.pipe(out); p.stderr.pipe(out);
	p.log = ""; p.stdout.on("data", (d) => (p.log += d));
	procs[r] = p;
}
const stop = (r, signal) => new Promise((done) => { procs[r].on("exit", done); procs[r].kill(signal); });
const up = (r) => until(async () => (await fetch(base(r) + "/restaurant")).ok, 60_000);
const listening = (r, n = 1) => until(() => procs[r].log.split("FANOUT_LISTENING").length - 1 >= n, 60_000);
const listens = (r) => procs[r].log.split("FANOUT_LISTENING").length - 1;
const post = (r, url, form) => fetch(base(r) + url, {method: "POST", body: new URLSearchParams(form), signal: AbortSignal.timeout(30_000)});
const order = (r, table, item) => post(r, `/tables/${table}/orders`, {item, quantity: "1"});

// ---- pages
async function kitchen(browser, r) {
	const page = await browser.newPage();
	await page.goto(base(r) + "/restaurant");
	await page.getByRole("link", {name: "Kitchen", exact: true}).click();
	await page.locator("#kitchen-orders").waitFor();
	await page.evaluate(() => { window.__e = []; for (const n of ["OrderPlaced", "ChannelOpened"]) document.body.addEventListener(n, () => window.__e.push(n)); window.__same = true; });
	page.count = (n) => page.evaluate((n) => window.__e.filter((x) => x === n).length, n);
	page.has = async (item) => (await page.locator("#kitchen-orders").textContent()).includes(item);
	page.rows = () => page.locator("#kitchen-orders tbody tr").count();
	return page;
}

const browser = await chromium.launch();
try {
	startPostgres(); await pgReady(); await sleep(1500); await pgReady();
	docker("exec", PG, "psql", "-U", "postgres", "-c", "create role shop login password 'shop'", "-c", "create database shop owner shop");
	execFileSync("docker", ["exec", "-i", PG, "psql", "-U", "postgres", "-d", "shop", "-v", "ON_ERROR_STOP=1"],
		{input: "set role shop;\n" + readFileSync(path.join(root, "outbound-postgres/src/main/resources/schema.sql"))});

	start("A"); start("B", {TTA_FANOUT_POSTGRES_LISTEN_URL: `jdbc:postgresql://localhost:${PROXY_PORT}/shop`});
	await up("A"); await up("B"); await listening("A"); await listening("B");

	console.log("\n1. An event on A reaches the pages of B");
	const restaurantB = await browser.newPage(); await restaurantB.goto(base("B") + "/restaurant");
	await post("A", "/reservations", {name: "Miller", persons: "2"});
	check("the guests seated on A show on B's Restaurant page", await until(async () => (await restaurantB.locator("#occupied-tables").textContent()).includes("Miller"), 10_000));
	const table = sql("select number from shop_table where guest = 'Miller'");
	const a = await kitchen(browser, "A"), b = await kitchen(browser, "B");
	const t = await order("A", table, "soup").then(() => Date.now());
	const okB = await until(() => b.has("soup"), 5000), okA = await until(() => a.has("soup"), 5000);
	check("the order placed on A shows on B's and A's Kitchen page", okB !== undefined && okA !== undefined, `B after ${okB} ms`);
	await sleep(500);
	check("each page got the event once", (await a.count("OrderPlaced")) === 1 && (await b.count("OrderPlaced")) === 1);

	console.log("\n2. The listen connections are killed, an order is placed, they return");
	const n = {A: listens("A"), B: listens("B")}, openedB = await b.count("ChannelOpened");
	sql("alter role shop nologin"); sql("select pg_terminate_backend(pid) from pg_stat_activity where application_name = 'fanout-listen'");
	await sleep(300);
	check("the order is accepted meanwhile", (await order("A", table, "salad")).status === 204);
	await sleep(1500);
	check("B's page is stale while nobody listens", !(await b.has("salad")));
	note(`A's own other page has it: ${await a.has("salad")}`);
	sql("alter role shop login");
	check("both pages end on the newest state", (await until(() => b.has("salad"))) !== undefined && (await until(() => a.has("salad"))) !== undefined);
	check("through ChannelOpened, without a new stream or reload", (await b.count("ChannelOpened")) > openedB && await b.evaluate(() => window.__same));

	console.log("\n3. B's listen connection goes silent (no close, no reset)");
	frozen = true; const f = Date.now(); const lost = procs.B.log.split("FANOUT_LISTEN_LOST").length;
	await order("A", table, "bread"); await sleep(1000);
	check("B's page is stale", !(await b.has("bread")));
	const found = await until(() => procs.B.log.split("FANOUT_LISTEN_LOST").length > lost, 40_000);
	check("B notices the dead connection", found !== undefined, `after ${((Date.now() - f) / 1000).toFixed(1)} s (probe after 10 s, 5 s for the answer)`);
	frozen = false;
	check("B's page ends on the newest state", (await until(() => b.has("bread"), 60_000)) !== undefined, `${((Date.now() - f) / 1000).toFixed(1)} s after it went silent`);

	console.log("\n4. Sending fails (no permission for pg_notify)");
	sql("revoke execute on function pg_notify(text, text) from public");
	const res = await order("A", table, "cheese");
	check("the request succeeds", res.status === 204);
	check("A's other page gets it", (await until(() => a.has("cheese"), 5000)) !== undefined);
	await sleep(1000); check("B's page does not", !(await b.has("cheese")));
	sql("grant execute on function pg_notify(text, text) to public");
	await order("A", table, "wine"); check("the next event brings B up to date", (await until(async () => (await b.has("wine")) && (await b.has("cheese")), 5000)) !== undefined);

	console.log("\n5. Postgres stops and returns");
	const ready = async (r) => { const x = await fetch(base(r) + "/q/health/ready"); return `${x.status} ${(await x.text()).replace(/\s+/g, " ")}`; };
	note(`ready before: ${await ready("B")}`);
	const o5 = await b.count("ChannelOpened"), l5 = listens("B");
	sql("alter role shop nologin");
	docker("stop", "-t", "2", PG); await sleep(1500);
	const s = Date.now(); check("a request that needs no database still works", (await fetch(base("B") + "/restaurant")).ok, `${Date.now() - s} ms`);
	const h = await ready("B"); check("the replica stays ready", h.startsWith("200"), h);
	const s2 = Date.now(); note(`an order meanwhile: ${(await order("A", table, "never")).status} after ${Date.now() - s2} ms`);
	// Nobody may log in until the order is stored, so it always falls into the gap.
	docker("start", PG); await pgReady();
	await sleep(1000); const gap = listens("B") === l5;
	sql(`insert into placed_order (table_number, item, quantity, status, placed_at) values (${table}, 'cake', 1, 'IN_KITCHEN', now())`);
	check("the order is stored before B listens again", gap);
	sql("alter role shop login");
	const back = await until(() => b.has("cake"), 60_000), backA = await until(() => a.has("cake"), 60_000);
	check("both pages end on the newest state, stored without a signal", back !== undefined && backA !== undefined, `B ${back} ms after it can log in`);
	note(`B: ${listens("B") - l5} new LISTEN, ${(await b.count("ChannelOpened")) - o5} ChannelOpened`);
	await listening("A", 1);

	console.log("\n6. A replica starts, is killed, starts and stops under load");
	let run = true, sent = 0, bad = 0; const times = [];
	const load = Promise.all([0, 1, 2, 3].map(async (w) => { while (run) { const q = Date.now(); const r = await order(w % 2 ? "A" : "B", table, `load-${w}-${sent}`); times.push(Date.now() - q); r.status === 204 ? sent++ : bad++; await sleep(20); } }));
	const l0 = Date.now();
	start("C"); await up("C"); const c = await kitchen(browser, "C"); await sleep(1500);
	await stop("C", "SIGKILL"); await sleep(1500); start("C"); await up("C"); await sleep(2000);
	const t0 = Date.now(); await stop("C", "SIGTERM"); note(`C stopped on SIGTERM in ${Date.now() - t0} ms`);
	start("C"); await up("C"); await sleep(1500);
	run = false; await load; times.sort((x, y) => x - y);
	check("no order failed", bad === 0, `${sent} orders in ${((Date.now() - l0) / 1000).toFixed(0)} s, median ${times[times.length >> 1]} ms, p99 ${times[Math.floor(times.length * 0.99)]} ms`);
	const total = Number(sql("select count(*) from placed_order"));
	for (const [name, page] of [["A", a], ["B", b], ["C", c]]) {
		const d = await until(async () => (await page.rows()) === total, 90_000);
		check(`${name}'s page shows all ${total} orders`, d !== undefined, `${d} ms after the last order`);
	}
	note(`listen connections: ${sql("select count(*) from pg_stat_activity where application_name = 'fanout-listen'")}`);
} catch (e) {
	failed++; console.log("FAIL  the script broke:", e);
} finally {
	await browser.close();
	for (const p of Object.values(procs)) p.kill("SIGKILL");
	proxy.close();
	try { docker("rm", "-f", PG); } catch { /* gone */ }
}
console.log(failed ? `\n${failed} failed` : "\nall passed");
process.exit(failed ? 1 : 0);
