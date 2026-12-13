import {fileURLToPath} from "node:url";
import * as esbuild from "esbuild";
import {serveFront, type DevReload} from "./server";
import {browserBundle, copyStatic} from "../scripts/bundles";

/**
 * The dev loop's Front server (npm run dev), next to `./mvnw quarkus:dev`. tsx watch restarts it on a change to
 * ui-hono or to the templates in inbound-http-json-vm; esbuild rebuilds the browser bundle on a change to browser/.
 * Either way the open page reloads (the live reload, this profile only). Assets are revalidated on every load.
 *
 * A change to Java is picked up by quarkus:dev on the next request: reload the page by hand.
 */
const port = Number(process.env.PORT ?? 3000);
const upstream = process.env.UPSTREAM ?? "http://127.0.0.1:8080";
const assetsDir = fileURLToPath(new URL("../dist/dev/assets", import.meta.url));

let id = String(Date.now());
const listeners = new Set<() => void>();
const devReload: DevReload = {
	id: () => id,
	onChange: (listener) => {
		listeners.add(listener);
		return () => listeners.delete(listener);
	},
};

copyStatic(assetsDir);
const context = await esbuild.context({
	...browserBundle(`${assetsDir}/js/front.js`),
	minify: false,
	plugins: [{
		name: "dev-reload",
		setup: (build) => build.onEnd((result) => {
			if (result.errors.length > 0) return;
			id = String(Date.now());
			for (const listener of listeners) listener();
		}),
	}],
});
await context.watch();

const server = serveFront({port, hostname: "127.0.0.1", upstream, version: "dev", assetsDir, immutable: false, devReload});
console.log(`Front server (dev) on http://127.0.0.1:${port}, upstream ${upstream}`);

for (const signal of ["SIGINT", "SIGTERM"] as const) {
	process.on(signal, async () => {
		await context.dispose();
		server.close();
		process.exit(0);
	});
}
