/** The User's language: which Message catalog they read, and the tag their numbers and dates are formatted with. */
export interface UserLanguage {
	/** One of the offered tags. It is also the `<html lang>`. */
	language: string;
	/** `language`, with the region of the browser's language where that has one: `de-CH` for `de`. */
	formatTag: string;
}

/**
 * The User's language is the first of: the `lang` cookie (what they chose in the switcher), the browser's languages in
 * their order, English. One that has no Message catalog is passed over, so a cookie that names a language no longer
 * offered does no harm.
 *
 * @param cookies the `document.cookie` or the `Cookie` header
 * @param browser the browser's languages, the preferred one first
 * @param offered the tags of the languages that have a Message catalog
 */
export function userLanguage(cookies: string, browser: readonly string[], offered: readonly string[]): UserLanguage {
	const chosen = /(?:^|;\s*)lang=([^;]*)/.exec(cookies)?.[1] ?? "";
	const language = [chosen, ...browser].map((tag) => match(tag, offered)).find((tag) => tag !== undefined) ?? "en";
	return {language, formatTag: browser.find((tag) => base(tag) === base(language)) ?? language};
}

/** The offered tag for `tag`: the same, else the one of the language without its region. */
function match(tag: string, offered: readonly string[]): string | undefined {
	const subtags = tag.toLowerCase().split("-");
	for (let n = subtags.length; n > 0; n--) {
		const shorter = subtags.slice(0, n).join("-");
		const found = offered.find((each) => each.toLowerCase() === shorter);
		if (found) return found;
	}
	return undefined;
}

const base = (tag: string): string => tag.toLowerCase().split("-")[0];
