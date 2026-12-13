import {createHash} from "node:crypto";
import {readdirSync, readFileSync, rmSync} from "node:fs";
import {join, relative} from "node:path";
import * as esbuild from "esbuild";
import {browserBundle, copyStatic, root} from "./bundles";

/*
 * The production build (npm run build, run by Maven): dist/assets/ (htmx, Bulma, the browser bundle) and
 * dist/server.mjs, the Front server bundled with its dependencies, so `node dist/server.mjs` needs no node_modules.
 *
 * The asset version comes from Maven (ASSET_VERSION = ${project.version}). A SNAPSHOT changes without a version
 * change, so a hash of the assets is appended to it: the URLs change whenever the content does.
 */
const dist = join(root, "dist");
const assetsDir = join(dist, "assets");
rmSync(dist, {recursive: true, force: true});
copyStatic(assetsDir);
await esbuild.build(browserBundle(join(assetsDir, "js/front.js")));

let version = process.env.ASSET_VERSION || "dev";
if (version.endsWith("-SNAPSHOT")) version += "-" + hashOf(assetsDir);

await esbuild.build({
	entryPoints: [join(root, "src/main.ts")],
	bundle: true,
	platform: "node",
	format: "esm",
	target: "node22",
	outfile: join(dist, "server.mjs"),
	define: {__ASSET_VERSION__: JSON.stringify(version)},
	sourcemap: true,
	logLevel: "warning",
});
console.log(`ui-hono built: dist/server.mjs and dist/assets/, asset version ${version}`);

function hashOf(dir: string): string {
	const hash = createHash("sha256");
	const files = readdirSync(dir, {recursive: true, withFileTypes: true})
		.filter((entry) => entry.isFile())
		.map((entry) => relative(dir, join(entry.parentPath, entry.name)))
		.sort();
	for (const file of files) {
		hash.update(file);
		hash.update(readFileSync(join(dir, file)));
	}
	return hash.digest("hex").slice(0, 10);
}
