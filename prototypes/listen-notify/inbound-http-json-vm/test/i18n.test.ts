import assert from "node:assert/strict";
import {readdirSync, readFileSync} from "node:fs";
import {dirname} from "node:path";
import {test, type TestContext} from "node:test";
import {fileURLToPath, pathToFileURL} from "node:url";

// The User's language, the translator behind infra/i18n.ts and the texts of problem details: pure functions, so no
// browser is needed, and only the project's own Message catalogs. Run by `npm test`.

// The package is in the path, so the path is searched for rather than written down.
const sources = fileURLToPath(new URL("../src/main/java/", import.meta.url));
const file = readdirSync(sources, {recursive: true, encoding: "utf8"})
	.find((path) => /cross[\\/]htmlrender[\\/]infra[\\/]language\.ts$/.test(path));
assert.ok(file, `no cross/htmlrender/infra/language.ts in ${sources}`);
const infra = pathToFileURL(`${sources}${dirname(file)}/`);
const {userLanguage} = await import(new URL("language.ts", infra).href);
const {createTranslator} = await import(new URL("translator.ts", infra).href);
const {withText} = await import(new URL("problem-text.ts", infra).href);

const offered = ["en", "de", "pt-BR"];

test("the language is the cookie's, else the browser's first with a catalog, else English", () => {
	const language = (cookies: string, browser: string[]) => userLanguage(cookies, browser, offered).language;
	assert.equal(language("a=1; lang=de; b=2", ["en-US"]), "de");
	assert.equal(language("", ["fr-FR", "de", "en"]), "de");
	assert.equal(language("", ["fr-FR"]), "en");
	assert.equal(language("", []), "en");
	assert.equal(language("", ["pt-BR"]), "pt-BR");
	assert.equal(language("slang=de", ["en"]), "en");
});

test("a cookie whose language has no catalog is ignored", () => {
	assert.equal(userLanguage("lang=fr", ["de"], offered).language, "de");
	assert.equal(userLanguage("lang=%", ["de"], offered).language, "de");
	assert.equal(userLanguage("lang=", [], offered).language, "en");
});

test("the formats borrow the region of the browser's language, the catalog doesn't", () => {
	assert.deepEqual(userLanguage("", ["de-CH", "en"], offered), {language: "de", formatTag: "de-CH"});
	assert.deepEqual(userLanguage("lang=de", ["en-US", "de-CH"], offered), {language: "de", formatTag: "de-CH"});
	assert.deepEqual(userLanguage("lang=de", ["en-US"], offered), {language: "de", formatTag: "de"});
});

const messages = {
	"app.language": "Sprache",
	"test.guests": ".input {$n :integer}\n.match $n\none {{{$n} Person}}\n* {{{$n} Personen}}",
	"test.wait": "Noch {$wait :duration style=long}",
	"test.markup": "{$name} <b>",
};
const german = () => createTranslator(messages, "de-CH");

test("numbers and dates have the format of the region", () => {
	assert.equal(german().formatNumber(1234567.5), new Intl.NumberFormat("de-CH").format(1234567.5));
	assert.notEqual(german().formatNumber(1234567.5), new Intl.NumberFormat("de").format(1234567.5));
	assert.equal(german().formatDate("2026-12-20T12:00:00Z"), "20.12.2026");
	assert.equal(german().translate("test.guests", {n: 12345}), `${new Intl.NumberFormat("de-CH").format(12345)} Personen`);
});

test("t formats the message of a code", () => {
	assert.equal(german().t("app.language"), "Sprache");
	assert.equal(german().translate("test.guests", {n: 1}), "1 Person");
	assert.equal(german().translate("test.wait", {wait: "PT1H30M"}), "Noch 1 Stunde, 30 Minuten");
	assert.equal(german().translate("test.markup", {name: "<i>"}), "<i> <b>");
});

test("translate falls back to the server's English, then to the code", () => {
	assert.equal(german().translate("app.language", {}, "Language"), "Sprache");
	assert.equal(german().translate("order.unknown", {}, "No such order"), "No such order");
	assert.equal(german().translate("order.unknown"), "order.unknown");
	assert.equal(german().translate("constructor"), "constructor");
});

test("a missing parameter shows its name and warns", (context: TestContext) => {
	const warn = context.mock.method(console, "warn", () => {});
	assert.equal(german().translate("test.markup"), "{$name} <b>");
	assert.equal(warn.mock.callCount(), 1);
	assert.match(String(warn.mock.calls[0].arguments[0]), /test\.markup/);
});

const catalog = (tag: string) =>
	JSON.parse(readFileSync(new URL(`../src/main/messages/${tag}.json`, import.meta.url), "utf8"));

test("a Business rule's problem gets its text from its type, with its members as the parameters", () => {
	const problem = {
		type: "https://example.org/problems/table-not-occupied",
		title: "Table not occupied",
		status: 409,
		table: 3,
	};
	const inGerman = JSON.parse(withText(JSON.stringify(problem), createTranslator(catalog("de"), "de").translate));
	assert.deepEqual(inGerman, {...problem, text: "Tisch 3 ist nicht besetzt."});
	const inEnglish = JSON.parse(withText(JSON.stringify(problem), createTranslator(catalog("en"), "en").translate));
	assert.equal(inEnglish.text, "Table 3 is not occupied.");
});

test("a problem's text falls back to detail, then title; about:blank and what is no object stay as they are", () => {
	const {translate} = createTranslator(catalog("de"), "de");
	const unknown = {type: "https://example.org/problems/unknown", title: "Unknown", detail: "Details"};
	assert.equal(JSON.parse(withText(JSON.stringify(unknown), translate)).text, "Details");
	assert.equal(JSON.parse(withText(JSON.stringify({...unknown, detail: undefined}), translate)).text, "Unknown");
	for (const body of [`{"type":"about:blank","title":"Not Found","status":404}`, "[1]", "{not json", ""]) {
		assert.equal(withText(body, translate), body);
	}
});

test("a violation gets the text of its code with its parameters, else its detail", () => {
	const {translate} = createTranslator({"test.max": "höchstens {$value :integer}"}, "de-CH");
	const problem = {
		type: "https://example.org/problems/invalid-input",
		title: "Invalid input",
		errors: [
			{detail: "must be at most 2000", pointer: "#/persons", code: "test.max", params: {value: 2000}},
			{detail: "unknown", pointer: "#/name", code: "test.unknown", params: {}},
			{detail: "written out", pointer: "#/item"},
		],
	};
	const errors = JSON.parse(withText(JSON.stringify(problem), translate)).errors;
	assert.deepEqual(errors.map((error: {text?: string}) => error.text),
		[`höchstens ${new Intl.NumberFormat("de-CH").format(2000)}`, "unknown", undefined]);
});
