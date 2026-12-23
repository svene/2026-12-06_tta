import {existsSync, readdirSync, readFileSync} from "node:fs";
import {basename, join, relative, resolve} from "node:path";
import {fileURLToPath} from "node:url";
import {parseMessage, validate} from "messageformat";

/** Message code -> message in MessageFormat 2. */
export type Catalog = Record<string, string>;

export interface Catalogs {
	/** BCP 47 tag -> complete catalog, for English and each language with a file in src/main/messages. */
	byTag: Map<string, Catalog>;
	/** Each one must fail the build. */
	errors: string[];
	warnings: string[];
	/** What was read: a change to one of them, or a new file in a folder, may change the catalogs. */
	files: string[];
	folders: string[];
}

interface Folder {
	byTag: Map<string, Catalog>;
	files: string[];
}

const ENGLISH = "en";
const here = fileURLToPath(new URL(".", import.meta.url));
const messagesDir = join(here, "src/main/messages");
const projectDir = join(here, "..");

/** Not searched for Message codes: generated code, tests, dependencies and build output. */
const notSearched = new Set(["generated", "target", "node_modules", "node", "dist", "test", "e2e-playwright"]);

/**
 * Merges the Message catalogs and checks the project's own messages, for the module that builds them. Node runs this
 * file as it is (22.18 or later strips the types).
 *
 * A language's message is the first of: the project's file src/main/messages/<tag>.json; the validation messages that
 * tta-i18n wrote to validationDir (the project's ValidationMessages*.properties over Hibernate Validator's); the English
 * message. So a page needs one catalog. A region such as pt-BR adds its messages to those of pt.
 *
 * @param validationDir the folder tta-i18n wrote; left out in a project without validation
 */
export function mergeCatalogs(validationDir?: string): Catalogs {
	const errors: string[] = [];
	const warnings: string[] = [];
	const own = readFolder(messagesDir, errors);
	const validation = validationDir ? readFolder(resolve(validationDir), errors) : {byTag: new Map<string, Catalog>(), files: []};
	const byTag = new Map<string, Catalog>();
	const result: Catalogs = {
		byTag, errors, warnings,
		files: [...own.files, ...validation.files],
		folders: [messagesDir, ...(validationDir ? [resolve(validationDir)] : [])].filter((folder) => existsSync(folder)),
	};
	if (validationDir && validation.files.length === 0) {
		warnings.push(`no validation messages in ${shown(validationDir)}: run ./mvnw verify once`);
	}
	if (!existsSync(join(messagesDir, `${ENGLISH}.json`))) errors.push(`${fileOf(ENGLISH)} is missing`);
	if (errors.length > 0) return result;

	const ownEnglish = own.byTag.get(ENGLISH)!;
	const english = {...validation.byTag.get(ENGLISH), ...ownEnglish};
	const validationCodes = new Set([...validation.byTag.values()].flatMap((messages) => Object.keys(messages)));

	for (const [tag, messages] of own.byTag) {
		for (const [code, message] of Object.entries(messages)) {
			const problem = checkMessage(message, english[code], validationCodes.has(code));
			if (problem) errors.push(`${fileOf(tag)}: ${code}: ${problem}`);
		}
	}

	byTag.set(ENGLISH, english);
	for (const tag of own.byTag.keys()) {
		if (tag === ENGLISH) continue;
		const translated = {...withBase(validation, tag), ...withBase(own, tag)};
		const missing = Object.keys(ownEnglish).filter((code) => !(code in translated));
		if (missing.length > 0) warnings.push(`${fileOf(tag)} lacks ${missing.join(", ")}: shown in English`);
		byTag.set(tag, {...english, ...translated});
	}

	const unused = codesWithoutUse(Object.keys(ownEnglish).filter((code) => !validationCodes.has(code)));
	if (unused.length > 0) {
		warnings.push(`${fileOf(ENGLISH)}: no TypeScript or Java source names ${unused.join(", ")}`
			+ " (fine for a code put together at runtime)");
	}
	return result;
}

/** What is wrong with a message of the project, if anything. */
function checkMessage(message: string, english: string | undefined, isValidationCode: boolean): string | undefined {
	let used: Set<string>;
	try {
		used = parameters(message);
	} catch (error) {
		return `invalid MessageFormat 2: ${(error as Error).message}`;
	}
	if (english === undefined) return isValidationCode ? undefined : `unknown Message code, ${fileOf(ENGLISH)} lacks it`;
	let known: Set<string>;
	try {
		known = parameters(english);
	} catch {
		return undefined; // reported for the English file
	}
	const extra = [...used].filter((name) => !known.has(name)).map((name) => `{$${name}}`);
	return extra.length > 0 ? `the English message has no parameter ${extra.join(", ")}` : undefined;
}

/** Throws for a message that isn't valid MessageFormat 2. */
function parameters(message: string): Set<string> {
	return validate(parseMessage(message)).variables;
}

/** The messages of a tag over those of the tags it builds on: pt, then pt-BR. */
function withBase({byTag}: Folder, tag: string): Catalog {
	const subtags = tag.split("-");
	return Object.assign({}, ...subtags.map((_, i) => byTag.get(subtags.slice(0, i + 1).join("-"))));
}

/** Every <tag>.json of the folder. */
function readFolder(folder: string, errors: string[]): Folder {
	const names = existsSync(folder) ? readdirSync(folder).filter((name) => name.endsWith(".json")).sort() : [];
	const byTag = new Map<string, Catalog>();
	for (const name of names) {
		const tag = basename(name, ".json");
		try {
			const [canonical] = Intl.getCanonicalLocales(tag);
			if (canonical !== tag) throw new Error(`the file must be named ${canonical}.json`);
			const messages: unknown = JSON.parse(readFileSync(join(folder, name), "utf8"));
			if (!isCatalog(messages)) throw new Error("not one flat object, Message code to message");
			byTag.set(tag, messages);
		} catch (error) {
			errors.push(`${shown(join(folder, name))}: ${(error as Error).message}`);
		}
	}
	return {byTag, files: names.map((name) => join(folder, name))};
}

function isCatalog(value: unknown): value is Catalog {
	return typeof value === "object" && value !== null && !Array.isArray(value)
		&& Object.values(value).every((message) => typeof message === "string");
}

/**
 * The codes that no TypeScript or Java source of the project has as a quoted string. A Problem type is a code too, an
 * absolute URI the server builds from a base and a slug: it is used if a source has its last path segment, the slug.
 */
function codesWithoutUse(codes: string[]): string[] {
	const sources: string[] = [];
	const collect = (folder: string): void => {
		for (const entry of readdirSync(folder, {withFileTypes: true})) {
			const path = join(folder, entry.name);
			if (entry.isDirectory()) {
				if (!notSearched.has(entry.name) && !entry.name.startsWith(".")) collect(path);
			} else if (/\.(ts|java)$/.test(entry.name)) {
				sources.push(readFileSync(path, "utf8"));
			}
		}
	};
	collect(projectDir);
	const quoted = (text: string) =>
		sources.some((source) => ['"', "'", "`"].some((quote) => source.includes(quote + text + quote)));
	return codes.filter((code) => !quoted(/^[a-z][a-z0-9+.-]*:/i.test(code) ? code.slice(code.lastIndexOf("/") + 1) : code));
}

function fileOf(tag: string): string {
	return shown(join(messagesDir, `${tag}.json`));
}

function shown(path: string): string {
	return relative(projectDir, path);
}
