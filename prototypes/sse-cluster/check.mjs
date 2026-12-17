// One SSE stream per route: when it opens, what arrives, when it is cut, and how late a UI event is after a silence.
//   node check.mjs <silence in s> <name>=<host:port>[,<hostname>] ...
// The name starts with on- or off- (the heartbeat); the event is a reservation posted to the first route of each.
import http from "node:http";
const [silence, ...args] = process.argv.slice(2);
const routes = args.map((a) => {
	const [name, rest] = a.split("=");
	const [address, host] = rest.split(",");
	const [hostname, port] = address.split(":");
	return {name, hostname, port, host: host ?? address, variant: name.split("-")[0]};
});
const s = (t0) => ((Date.now() - t0) / 1000).toFixed(1);
const posted = {};
for (const r of routes) {
	const t0 = Date.now();
	Object.assign(r, {t0, beats: 0, events: []});
	r.req = http.get({hostname: r.hostname, port: r.port, path: "/ui-events", agent: false, headers: {Host: r.host, Accept: "text/event-stream"}}, (res) => {
		r.status = res.statusCode;
		r.headers = s(t0);
		res.setEncoding("utf8");
		res.on("data", (d) => {
			r.first ??= s(t0);
			r.beats += (d.match(/^:$/gm) ?? []).length;
			for (const [, e] of d.matchAll(/^event: (.*)$/gm)) r.events.push(`${e} +${posted[r.variant] ? Date.now() - posted[r.variant] : "?"}ms`);
		});
		const cut = (how) => { r.cut ??= `${s(t0)} s (${how})`; };
		res.on("end", () => cut("ended"));
		res.on("error", (e) => cut(e.code ?? e.message));
	});
	r.req.on("error", (e) => { r.cut ??= `${s(t0)} s (${e.code ?? e.message})`; });
}
setTimeout(() => {
	for (const variant of new Set(routes.map((r) => r.variant))) {
		const r = routes.find((x) => x.variant === variant);
		posted[variant] = Date.now();
		const body = "name=Ann&persons=2";
		http.request({hostname: r.hostname, port: r.port, path: "/reservations", method: "POST", headers: {Host: r.host, "Content-Type": "application/x-www-form-urlencoded", "Content-Length": body.length}},
			(res) => { console.log(`POST via ${r.name}: ${res.statusCode}`); res.resume(); }).end(body);
	}
}, silence * 1000);
setTimeout(() => {
	console.table(Object.fromEntries(routes.map((r) => [r.name, {status: r.status, "headers s": r.headers, "first byte s": r.first, heartbeats: r.beats, cut: r.cut ?? "open", events: r.events.join(", ") || "none"}])));
	process.exit();
}, silence * 1000 + 8000);
