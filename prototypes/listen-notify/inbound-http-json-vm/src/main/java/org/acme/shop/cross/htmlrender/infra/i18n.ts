import {english, manifest} from "virtual:i18n";
import {userLanguage} from "./language";
import {createTranslator, type Translator} from "./translator";

/*
 * The User's language and its Message catalog, in the browser. It runs when the bundle is parsed, in the shell's <head>:
 * it picks the language, sets <html lang> and starts the fetch of the catalog. English is in the bundle and needs none.
 *
 * Until the catalog is there the functions answer English. No template sees that: the `hono` extension has every answer
 * wait for `catalogLoaded`, and `page-table` draws the frame after it.
 */

/** The tags of the languages with a Message catalog. */
export const offered: readonly string[] = ["en", ...Object.keys(manifest)];

const inEnglish = userLanguage("", navigator.languages, ["en"]);
const wanted = userLanguage(document.cookie, navigator.languages, offered);

let shown = inEnglish;
let translator: Translator = createTranslator(english, inEnglish.formatTag);
let loaded = wanted.language === "en";
document.documentElement.lang = wanted.language;

/** Whether the texts are final. If not yet, `catalogLoaded` says when. */
export const isCatalogLoaded = (): boolean => loaded;

/** Never rejects: a catalog that doesn't load (a 404 during a rolling deploy, say) leaves the page in English. */
export const catalogLoaded: Promise<void> = loaded ? Promise.resolve() : load(manifest[wanted.language]);

async function load(url: string): Promise<void> {
	try {
		const answer = await fetch(url);
		if (!answer.ok) throw new Error(`status ${answer.status}`);
		translator = createTranslator(await answer.json(), wanted.formatTag);
		shown = wanted;
	} catch (error) {
		console.warn(`i18n: no Message catalog ${url}, the page is in English:`, error);
		document.documentElement.lang = inEnglish.language;
	}
	loaded = true;
}

/** The tag of the language the page is in. */
export const shownLanguage = (): string => shown.language;

/** A language's name in that language: "Deutsch", "français". */
export const languageName = (tag: string): string => new Intl.DisplayNames([tag], {type: "language"}).of(tag) ?? tag;

/** Remembers the language in the `lang` cookie for a year and loads the page again in it. */
export function chooseLanguage(tag: string): void {
	document.cookie = `lang=${tag}; Path=/; SameSite=Lax; Max-Age=31536000`;
	location.reload();
}

/** The text of a Message code of en.json, in the User's language: `t("app.language")`. */
export const t: Translator["t"] = (code, ...params) => translator.t(code, ...params);

/** The text of a code the server sent; without a message for it, the server's English text, else the code. */
export const translate: Translator["translate"] = (code, params, englishText) =>
	translator.translate(code, params, englishText);

/** `1234` as "1,234", or as the User's language writes it. */
export const formatNumber: Translator["formatNumber"] = (n, options) => translator.formatNumber(n, options);

/** An ISO 8601 instant as a date, or, with `{timeStyle: "medium"}`, as a time of day, "7:04:12 PM". */
export const formatDate: Translator["formatDate"] = (iso, options) => translator.formatDate(iso, options);
