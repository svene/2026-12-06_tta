import type {Translator} from "./translator";

/**
 * Problem details (RFC 9457) with their texts in the User's language, for the form-problems extension, which only shows
 * text. Each violation of `errors` that has a `code` gets `text`, its message with its `params`; a problem of one of the
 * application's own types gets `text` from its type, the Problem type being the Message code of a Business rule, with
 * the problem's members (`table`, say) as the parameters. Without a message for a code the text is the server's
 * English, `detail` (or `title`). `detail`, `title` and every other member stay as they are; so does a problem of type
 * `about:blank`, which the extension shows as a generic text with the status.
 *
 * Where it runs: in the browser in the `hono` extension, with htmx + Hono; in the Front server's pass-through, with
 * Hono in front; in the Render server, which Quarkus asks for it, with Hono behind. Anything that is not a JSON
 * object is answered unchanged.
 *
 * @param body      the answer's text, application/problem+json
 * @param translate the User's translate, of infra/i18n.ts
 */
export function withText(body: string, translate: Translator["translate"]): string {
	let problem: unknown;
	try {
		problem = JSON.parse(body);
	} catch {
		return body;
	}
	if (!isObject(problem)) return body;
	if (Array.isArray(problem.errors)) {
		for (const error of problem.errors) {
			if (!isObject(error) || typeof error.code !== "string") continue;
			const params = isObject(error.params) ? error.params : {};
			error.text = translate(error.code, params, typeof error.detail === "string" ? error.detail : undefined);
		}
	}
	const type = problem.type;
	const english = typeof problem.detail === "string" ? problem.detail : problem.title;
	if (typeof type === "string" && type !== "about:blank" && typeof english === "string") {
		problem.text = translate(type, problem, english);
	}
	return JSON.stringify(problem);
}

function isObject(value: unknown): value is Record<string, any> {
	return typeof value === "object" && value !== null && !Array.isArray(value);
}
