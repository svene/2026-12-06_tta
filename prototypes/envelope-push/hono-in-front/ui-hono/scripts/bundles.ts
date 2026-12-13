import {cpSync, mkdirSync} from "node:fs";
import {dirname, join} from "node:path";
import {fileURLToPath} from "node:url";
import type * as esbuild from "esbuild";

/** What the production build (scripts/build.ts) and the dev server (src/dev.ts) share. */
export const root = join(dirname(fileURLToPath(import.meta.url)), "..");

/** htmx and Bulma, vendored under static/, into the assets directory. */
export function copyStatic(assetsDir: string): void {
	mkdirSync(assetsDir, {recursive: true});
	cpSync(join(root, "static"), assetsDir, {recursive: true});
}

/** The browser bundle: browser/main.ts and what it imports, one IIFE. */
export function browserBundle(outfile: string): esbuild.BuildOptions {
	return {
		entryPoints: [join(root, "browser/main.ts")],
		bundle: true,
		platform: "browser",
		format: "iife",
		minify: true,
		sourcemap: true,
		outfile,
		logLevel: "warning",
	};
}
