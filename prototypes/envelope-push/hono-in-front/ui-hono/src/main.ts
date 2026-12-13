import {fileURLToPath} from "node:url";
import {serveFront} from "./server";

/** Set by the build (scripts/build.ts): the version in every asset URL. */
declare const __ASSET_VERSION__: string;

/**
 * The production entry, bundled into dist/server.mjs next to dist/assets/. Listens on HOST:PORT (default
 * 0.0.0.0:3000) and passes on to UPSTREAM (default http://127.0.0.1:8080, Quarkus in the same pod or on the same host).
 */
const port = Number(process.env.PORT ?? 3000);
const hostname = process.env.HOST ?? "0.0.0.0";
const upstream = process.env.UPSTREAM ?? "http://127.0.0.1:8080";

serveFront({
	port,
	hostname,
	upstream,
	version: __ASSET_VERSION__,
	assetsDir: fileURLToPath(new URL("./assets", import.meta.url)),
	immutable: true,
});
console.log(`Front server on http://${hostname}:${port}, assets ${__ASSET_VERSION__}, upstream ${upstream}`);
