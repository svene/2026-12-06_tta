import {after, before, describe, test} from "node:test";
import assert from "node:assert/strict";
import {createServer, type IncomingMessage, type Server, type ServerResponse} from "node:http";
import {mkdtempSync, mkdirSync, rmSync, writeFileSync} from "node:fs";
import {tmpdir} from "node:os";
import {join} from "node:path";
import type {AddressInfo} from "node:net";
import type {ServerType} from "@hono/node-server";
import {serveFront} from "../src/server";
import {defaultPage, pageList} from "../src/pages";

/*
 * The Front server against a stub upstream: real sockets on both sides, no Quarkus. The stub answers every envelope
 * with a route the templates do not know, so render() writes its "route not found" HTML: the tests check what the
 * Front server does, not what a template draws. A request header `x-stub-status` makes the stub answer that status.
 */

type Seen = {method: string; url: string; headers: IncomingMessage["headers"]; body: string};

const seen: Seen[] = [];
let upstream: Server;
let front: ServerType;
let base: string;
let assetsDir: string;
const page = pageList[0]!;

function stub(req: IncomingMessage, res: ServerResponse): void {
	let body = "";
	req.on("data", (chunk) => (body += chunk));
	req.on("end", () => {
		seen.push({method: req.method!, url: req.url!, headers: req.headers, body});
		const status = Number(req.headers["x-stub-status"] ?? 0);
		const url = new URL(req.url!, "http://stub");
		if (status === 302 || status === 301) {
			res.writeHead(status, {Location: "/login?next=%2F"}).end();
		} else if (status) {
			res.writeHead(status, {"Content-Type": "text/plain", "X-Stub": "yes"}).end(`upstream ${status}`);
		} else if (url.pathname === "/broken-envelope" || req.headers["x-stub-broken"]) {
			res.writeHead(200, {"Content-Type": "application/json"}).end("{not json");
		} else if (url.pathname.startsWith("/uiroute/")) {
			const name = decodeURIComponent(url.pathname.slice("/uiroute/".length));
			res.writeHead(200, {"Content-Type": "application/json"})
				.end(JSON.stringify({route: `stub:${name}${url.search}`, vm: {}}));
		} else if (url.pathname === "/no-content") {
			res.writeHead(204, {"HX-Trigger": "changed"}).end();
		} else if (url.pathname === "/problem") {
			res.writeHead(400, {"Content-Type": "application/problem+json"}).end(`{"title":"Bad"}`);
		} else {
			res.writeHead(201, [
				["Content-Type", "application/json"],
				["Location", "/things/1"],
				["Set-Cookie", "a=1; Path=/"],
				["Set-Cookie", "b=2; Path=/; HttpOnly"],
			]).end(JSON.stringify({echo: body}));
		}
	});
}

before(async () => {
	upstream = createServer(stub);
	await new Promise<void>((resolve) => upstream.listen(0, "127.0.0.1", resolve));
	assetsDir = mkdtempSync(join(tmpdir(), "ui-hono-test-"));
	mkdirSync(join(assetsDir, "js"));
	writeFileSync(join(assetsDir, "js/front.js"), "/* bundle */");
	front = serveFront({
		port: 0,
		hostname: "127.0.0.1",
		upstream: `http://127.0.0.1:${(upstream.address() as AddressInfo).port}`,
		version: "1.2.3",
		assetsDir,
		immutable: true,
	});
	await new Promise<void>((resolve) => front.once("listening", resolve));
	base = `http://127.0.0.1:${(front.address() as AddressInfo).port}`;
});

after(async () => {
	await new Promise((resolve) => front.close(resolve));
	await new Promise((resolve) => upstream.close(resolve));
	rmSync(assetsDir, {recursive: true, force: true});
});

function last(): Seen {
	return seen[seen.length - 1]!;
}

describe("pass-through", () => {
	test("method, body, status and headers reach the other side unchanged", async () => {
		const res = await fetch(`${base}/things?x=1`, {
			method: "POST",
			headers: {"Content-Type": "application/x-www-form-urlencoded", "HX-Request": "true", Cookie: "s=1"},
			body: "name=Ann&persons=2",
			redirect: "manual",
		});
		assert.equal(res.status, 201);
		assert.equal(await res.text(), JSON.stringify({echo: "name=Ann&persons=2"}));
		assert.equal(res.headers.get("location"), "/things/1");
		assert.deepEqual(res.headers.getSetCookie(), ["a=1; Path=/", "b=2; Path=/; HttpOnly"]);
		assert.equal(last().method, "POST");
		assert.equal(last().url, "/things?x=1");
		assert.equal(last().headers["content-type"], "application/x-www-form-urlencoded");
		assert.equal(last().headers["hx-request"], "true");
		assert.equal(last().headers["cookie"], "s=1");
	});

	test("X-Forwarded-* from the browser are dropped and fresh ones set", async () => {
		await fetch(`${base}/things`, {
			headers: {"X-Forwarded-For": "6.6.6.6", "X-Forwarded-Host": "evil.example", "X-Forwarded-Proto": "https", Forwarded: "for=6.6.6.6"},
		});
		const headers = last().headers;
		assert.equal(headers["x-forwarded-for"], "127.0.0.1");
		assert.equal(headers["x-forwarded-host"], new URL(base).host);
		assert.equal(headers["x-forwarded-proto"], "http");
		assert.equal(headers["forwarded"], undefined);
	});

	test("a 204 stays without a body and without a content type; HX-Trigger is kept", async () => {
		const res = await fetch(`${base}/no-content`, {method: "DELETE"});
		assert.equal(res.status, 204);
		assert.equal(res.headers.get("content-type"), null);
		assert.equal(res.headers.get("hx-trigger"), "changed");
	});

	test("problem details pass unchanged", async () => {
		const res = await fetch(`${base}/problem`, {method: "POST", body: ""});
		assert.equal(res.status, 400);
		assert.equal(res.headers.get("content-type"), "application/problem+json");
		assert.equal(await res.text(), `{"title":"Bad"}`);
	});

	test("a redirect is passed on, not followed", async () => {
		const res = await fetch(`${base}/things`, {headers: {"x-stub-status": "302"}, redirect: "manual"});
		assert.equal(res.status, 302);
		assert.equal(res.headers.get("location"), "/login?next=%2F");
	});
});

describe("Page URL", () => {
	test("a full load gets the shell, with the page's routes rendered in it", async () => {
		const res = await fetch(`${base}${page.path}`);
		assert.equal(res.status, 200);
		assert.match(res.headers.get("vary") ?? "", /HX-Request, HX-Request-Type/);
		const body = await res.text();
		assert.match(body, /^<!doctype html>/);
		assert.match(body, /<main id="app">/);
		assert.match(body, /\/assets\/1\.2\.3\/js\/front\.js/);
		for (const route of page.routes) assert.ok(body.includes(`stub:${route.name}`), route.name);
		for (const p of pageList) assert.ok(body.includes(`href="${p.path}"`), p.path);
	});

	test("an htmx request gets the fragment, with the title first", async () => {
		const res = await fetch(`${base}${page.path}`, {headers: {"HX-Request": "true", "HX-Request-Type": "partial"}});
		const body = await res.text();
		assert.match(res.headers.get("vary") ?? "", /HX-Request, HX-Request-Type/);
		assert.match(body, /^<title>[^<]+<\/title>/);
		assert.doesNotMatch(body, /<!doctype html>/);
		for (const route of page.routes) assert.ok(body.includes(`stub:${route.name}`), route.name);
	});

	test("htmx's history restore (HX-Request-Type: full) gets the shell", async () => {
		const res = await fetch(`${base}${page.path}`, {headers: {"HX-Request": "true", "HX-Request-Type": "full"}});
		assert.match(await res.text(), /^<!doctype html>/);
	});

	test("the envelopes are fetched as JSON, fresh, with the page's query", async () => {
		seen.length = 0;
		await fetch(`${base}${page.path}?q=a%20b`, {headers: {"If-None-Match": "\"x\"", Accept: "text/html"}});
		assert.equal(seen.length, page.routes.length);
		for (const s of seen) {
			assert.match(s.url, /^\/uiroute\/[^?]+\?q=a(\+|%20)b/);
			assert.equal(s.headers["accept"], "application/json");
			assert.equal(s.headers["if-none-match"], undefined);
		}
	});

	for (const status of [401, 403]) {
		test(`a ${status} from Quarkus is passed on, not rendered`, async () => {
			for (const url of [`${base}${page.path}`, `${base}/uiroute/${page.routes[0]!.name}`]) {
				const res = await fetch(url, {headers: {"x-stub-status": String(status), "HX-Request": "true"}});
				assert.equal(res.status, status);
				assert.equal(res.headers.get("x-stub"), "yes");
				assert.equal(await res.text(), `upstream ${status}`);
			}
		});
	}

	test("another failure becomes the Front server's HTML, with Quarkus's status", async () => {
		const res = await fetch(`${base}${page.path}`, {headers: {"x-stub-status": "404"}});
		assert.equal(res.status, 404);
		const body = await res.text();
		assert.match(body, /^<!doctype html>/);
		assert.match(body, /The server answered 404/);
		assert.doesNotMatch(body, /upstream 404/);
	});

	test("an envelope that cannot be rendered is a 500 with an error banner", async () => {
		const res = await fetch(`${base}${page.path}`, {headers: {"x-stub-broken": "1", "HX-Request": "true"}});
		assert.equal(res.status, 500);
		assert.match(await res.text(), /could not be rendered/);
	});
});

describe("/uiroute/:name", () => {
	test("answers the rendered HTML of the envelope, with the request's query", async () => {
		const res = await fetch(`${base}/uiroute/${page.routes[0]!.name}?id=7`, {headers: {"HX-Request": "true"}});
		assert.equal(res.status, 200);
		assert.match(res.headers.get("content-type") ?? "", /text\/html/);
		assert.ok((await res.text()).includes(`stub:${page.routes[0]!.name}?id=7`));
		assert.equal(last().headers["accept"], "application/json");
	});
});

describe("assets", () => {
	test("are served under the current version only, cached for a year", async () => {
		const res = await fetch(`${base}/assets/1.2.3/js/front.js`);
		assert.equal(res.status, 200);
		assert.equal(res.headers.get("cache-control"), "public, max-age=31536000, immutable");
		assert.equal(await res.text(), "/* bundle */");
		assert.equal((await fetch(`${base}/assets/1.2.2/js/front.js`)).status, 404);
		assert.equal((await fetch(`${base}/assets/1.2.3/js/missing.js`)).status, 404);
	});
});

test("/ redirects to the default page, the first entry of the Page table", async () => {
	const res = await fetch(`${base}/`, {redirect: "manual"});
	assert.equal(res.status, 302);
	assert.equal(defaultPage, pageList[0]);
	assert.equal(res.headers.get("location"), defaultPage!.path);
});
