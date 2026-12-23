import {createHash} from "node:crypto";
import {existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync} from "node:fs";
import {basename, dirname, join} from "node:path";
import * as esbuild from "esbuild";
import {mergeCatalogs} from "./catalogs.ts";

/*
 * Builds the browser bundle and the shell that loads it: `npm run build` (run by Maven), and `npm run watch`, which
 * rebuilds on each change of a template, of the shell or of a message file.
 *
 * The bundle's name holds the Bundle version, a hash of its content: hx-hono-<hash>.js. So a browser may keep the file
 * for good (BundleCaching), and a page load after a deploy never gets an old one. The shell's source names
 * /js/hono/hx-hono.js; the copy written here, the one Shell.java serves, names the hashed file. The source lies outside
 * src/main/resources: Maven, an IDE or Quarkus dev mode would copy it over this one, without the hash.
 *
 * The bundle holds the English Message catalog and the file name of each other one, /i18n/<tag>-<hash>.json. That name
 * changes with the catalog, so the bundle's does too, and the Bundle version covers the catalogs.
 */
const classes = "target/classes";
const bundleDir = `${classes}/META-INF/resources/js/hono`;
const shellSource = "src/main/shell/index.html";
const shell = `${classes}/shell/index.html`;
const catalogDir = `${classes}/META-INF/resources/i18n`;
const unhashed = "/js/hono/hx-hono.js";

const watch = process.argv.includes("--watch");

/** After each build, and last: JsBundleWatcher takes a newer shell as the sign that a new bundle is there. */
const writeShell = {
	name: "write-shell",
	setup(build) {
		// The shell counts as a file of the bundle, so --watch rebuilds when it changes.
		build.onResolve({filter: /\/main\.ts$/}, ({kind, path, resolveDir}) =>
			kind === "entry-point" ? {path: join(resolveDir, path), watchFiles: [join(resolveDir, shellSource)]} : undefined);
		build.onEnd(({errors, metafile}) => {
			if (errors.length > 0) return;
			const bundle = Object.keys(metafile.outputs).find((file) => file.endsWith(".js"));
			const parts = readFileSync(shellSource, "utf8").split(`"${unhashed}"`);
			if (parts.length !== 2) {
				return {errors: [{text: `${shellSource} must load "${unhashed}" exactly once, not ${parts.length - 1} times`}]};
			}
			const html = parts.join(`"/js/hono/${basename(bundle)}"`);
			if (existsSync(shell) && readFileSync(shell, "utf8") === html) return;
			mkdirSync(dirname(shell), {recursive: true});
			writeFileSync(shell, html);
		});
	},
};

/**
 * The module "virtual:i18n" (cross/htmlrender/infra/virtual-i18n.d.ts): the merged Message catalogs, checked. A finding is
 * an error or a warning of the build.
 */
const i18n = {
	name: "i18n",
	setup(build) {
		build.onResolve({filter: /^virtual:i18n$/}, ({path}) => ({path, namespace: "i18n"}));
		build.onLoad({filter: /.*/, namespace: "i18n"}, () => {
			const {byTag, errors, warnings, files, folders} = mergeCatalogs();
			const findings = {
				errors: errors.map((text) => ({text})),
				warnings: warnings.map((text) => ({text})),
				watchFiles: files,
				watchDirs: folders,
			};
			if (errors.length > 0) return findings;
			const {en, ...others} = Object.fromEntries(byTag);
			const manifest = writeCatalogs(others);
			const contents = `export const english = ${JSON.stringify(en)};\nexport const manifest = ${JSON.stringify(manifest)};`;
			return {...findings, contents, loader: "js"};
		});
	},
};

/** Writes each catalog as <tag>-<hash>.json, without those of earlier builds. Returns tag -> URL. */
function writeCatalogs(catalogs) {
	const manifest = {};
	mkdirSync(catalogDir, {recursive: true});
	const earlier = new Set(readdirSync(catalogDir));
	for (const [tag, catalog] of Object.entries(catalogs)) {
		const json = JSON.stringify(catalog);
		const file = `${tag}-${createHash("sha256").update(json).digest("hex").slice(0, 8).toUpperCase()}.json`;
		if (!earlier.delete(file)) writeFileSync(join(catalogDir, file), json);
		manifest[tag] = `/i18n/${file}`;
	}
	for (const file of earlier) rmSync(join(catalogDir, file));
	return manifest;
}

const options = {
	entryPoints: [{in: "src/main/java/org/acme/shop/cross/htmlrender/app/main.ts", out: "hx-hono"}],
	entryNames: "[name]-[hash]",
	outdir: bundleDir,
	bundle: true,
	platform: "browser",
	format: "iife",
	minify: !watch,
	sourcemap: true,
	metafile: true,
	logLevel: "info",
	plugins: [i18n, writeShell],
};

// Bundles of earlier builds have other names, so nothing overwrites them: without this they would end up in the jar.
rmSync(bundleDir, {recursive: true, force: true});
if (watch) {
	await (await esbuild.context(options)).watch();
} else {
	await esbuild.build(options).catch(() => process.exit(1)); // esbuild has printed the errors
}
