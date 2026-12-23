declare const htmx: any;

/**
 * Registers the `form-problems` htmx 4 extension, which shows a form's problem details (RFC 9457) the way the browser
 * shows its own constraint violations. Called once, by the esbuild entry app/main.ts, after the `hono` extension, which
 * stops the swap of a form's problem details and does not mark the form failed.
 *
 * It only shows text and has no Message catalog: the texts in the User's language come ready, as `text` members of the
 * problem details (see problem-text.ts) and as attributes of the fields. So it works the same in both UIs.
 *
 * It acts on an answer only when the request came from a form and the answer is `application/problem+json`:
 * - a problem of one of the application's own types with `errors` (invalid input, or a Business rule that names its
 *   field): each entry whose pointer `#/x` names a field `[name="x"]` of the form gets the entry's text as its custom
 *   validity, cleared by the next edit of the field; the first such field reports it, so the browser shows the
 *   message, focuses the field and marks it `:user-invalid`;
 * - any other entry (a pointer of `#`, a nested pointer, one with no matching field), and a problem without `errors`:
 *   the text goes to the form's `[data-form-problems]` element, else to `#error-banner`. For the application's own
 *   types it is the problem's text; for `about:blank` it is a generic text with the status.
 * An entry's text, and a problem's, is its `text`, else `detail` (or `title`): `text` is missing for a code without a
 * message. Sending the form again clears `[data-form-problems]`.
 *
 * It acts on a field the browser finds invalid too (the `invalid` event), before a request is sent: a field that
 * carries the text of the validity state it is in, `data-validity-value-missing` for `valueMissing` say (written by
 * attrs() from the View model's messages), gets that text as its custom validity, so the browser's message for a
 * constraint is the server's, word for word. The next edit clears it.
 *
 * @param requestFailed the generic text in the User's language; the status is put behind it. A function, since the
 *     Message catalog may not be loaded yet when the extension registers
 */
export function registerFormProblemsExtension(requestFailed: () => string): void {
	// Capturing: `invalid` does not bubble.
	document.addEventListener("invalid", (event) => showValidityText(event.target), true);
	htmx.registerExtension("form-problems", {
		htmx_before_request: (elt: Element) => {
			if (!(elt instanceof HTMLFormElement)) return;
			const problems = elt.querySelector("[data-form-problems]");
			if (problems) problems.textContent = "";
		},

		htmx_after_request: (elt: Element, detail: any) => {
			if (!(elt instanceof HTMLFormElement)) return;
			const ctx = detail.ctx;
			const contentType: string = ctx.response?.headers?.get?.("content-type") ?? "";
			if (!contentType.includes("application/problem+json")) return;
			showProblem(elt, parse(ctx.text), `${requestFailed()} (${ctx.response?.status ?? 0})`);
		},
	});
}

/** Problem details as the extension reads them; `text` is added where the templates run, see problem-text.ts. */
export interface Problem {
	type?: string;
	title?: string;
	detail?: string;
	text?: string;
	errors?: {detail: string; pointer: string; text?: string}[];
}

function parse(text: string | undefined): Problem {
	try {
		return text ? JSON.parse(text) : {};
	} catch {
		return {};
	}
}

function showProblem(form: HTMLFormElement, problem: Problem, genericText: string): void {
	const texts: string[] = [];
	let first: HTMLInputElement | null = null;
	if (!problem.type || problem.type === "about:blank") {
		texts.push(genericText);
	} else if (Array.isArray(problem.errors)) {
		for (const error of problem.errors) {
			const text = error.text ?? error.detail;
			const field = fieldOf(form, error.pointer);
			if (!field) {
				texts.push(text);
				continue;
			}
			setValidity(field, text);
			first ??= field;
		}
	} else {
		texts.push(problem.text ?? problem.detail ?? problem.title ?? genericText);
	}
	if (texts.length > 0) showText(form, texts.join(" "));
	first?.reportValidity();
}

/** The validity states in the order the browser reports them; a field in several shows the first one's text. */
const VALIDITY_STATES = ["valueMissing", "typeMismatch", "patternMismatch", "tooLong", "tooShort", "rangeUnderflow",
	"rangeOverflow", "stepMismatch", "badInput"] as const;

/** On `invalid`: the text of the first validity state the field is in and has a text for. */
function showValidityText(target: EventTarget | null): void {
	if (!(target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement || target instanceof HTMLSelectElement)) return;
	// A custom validity of its own (the server's violation) is shown as it is.
	if (target.validity.customError) return;
	for (const state of VALIDITY_STATES) {
		const text = target.dataset[`validity${state[0].toUpperCase()}${state.slice(1)}`];
		if (target.validity[state] && text) {
			setValidity(target as HTMLInputElement, text);
			return;
		}
	}
}

/** Sets the field's custom validity until its next edit. */
function setValidity(field: HTMLInputElement, text: string): void {
	field.setCustomValidity(text);
	// One-shot, and assigned rather than added: a second answer for the same field replaces the listener.
	field.oninput = () => {
		field.setCustomValidity("");
		field.oninput = null;
	};
}

/** The form's field for a pointer `#/x`; null for `#`, a nested pointer, or no such field. */
function fieldOf(form: HTMLFormElement, pointer: string): HTMLInputElement | null {
	const match = /^#\/([^/]+)$/.exec(pointer ?? "");
	if (!match) return null;
	const name = match[1].replace(/~1/g, "/").replace(/~0/g, "~");
	const field = form.querySelector(`[name="${CSS.escape(name)}"]`);
	return field instanceof HTMLInputElement || field instanceof HTMLTextAreaElement || field instanceof HTMLSelectElement
		? field as HTMLInputElement
		: null;
}

function showText(form: HTMLFormElement, text: string): void {
	const target = form.querySelector("[data-form-problems]");
	if (target) {
		target.textContent = text;
		return;
	}
	const banner = document.getElementById("error-banner");
	if (!banner) return;
	banner.textContent = text;
	banner.hidden = false;
}
