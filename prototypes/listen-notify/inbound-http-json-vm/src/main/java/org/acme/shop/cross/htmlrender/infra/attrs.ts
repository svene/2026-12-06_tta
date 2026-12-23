import {raw} from "hono/html";
import {HtmlEscapedString} from "hono/utils/html";
import {translate} from "./i18n";

const NAME = /^[a-z][a-z0-9-]*$/;
const STATE = /^[a-z][a-zA-Z]*$/;

/** A Message code with its parameters, as the View model carries it for a validity state. */
export interface ValidityMessage {
	code: string;
	params?: Record<string, unknown>;
}

/**
 * Field constraints as input attributes: `<input name="persons" ${attrs(vm.constraints.persons)}>`. The only place that
 * writes attributes from data: each name must be a plain attribute name, each value is escaped, so a view model can
 * neither break out of the tag nor add an event handler. A missing map writes nothing.
 *
 * With `messages`, the Message code of each validity state the field can be in, the field carries that state's text in
 * the User's language too: `valueMissing` as `data-validity-value-missing="must not be blank"`. On `invalid` the
 * form-problems extension makes it the field's message, so the browser says what the server would. A code without a
 * message writes nothing, and the browser shows its own.
 */
export function attrs(attributes: Record<string, string> | undefined,
	messages?: Record<string, ValidityMessage> | undefined): HtmlEscapedString {
	const parts: string[] = [];
	for (const [name, value] of Object.entries(attributes ?? {})) {
		if (!NAME.test(name) || name.startsWith("on")) throw new Error(`not an input attribute: ${name}`);
		parts.push(`${name}="${escape(value)}"`);
	}
	for (const [state, message] of Object.entries(messages ?? {})) {
		if (!STATE.test(state)) throw new Error(`not a validity state: ${state}`);
		// No message for the code: no attribute, and the browser's own message.
		const text = translate(message.code, message.params ?? {}, "");
		if (!text) continue;
		parts.push(`data-validity-${state.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`)}="${escape(text)}"`);
	}
	return raw(parts.join(" "));
}

function escape(value: string): string {
	return String(value)
		.replace(/&/g, "&amp;")
		.replace(/"/g, "&quot;")
		.replace(/'/g, "&#39;")
		.replace(/</g, "&lt;")
		.replace(/>/g, "&gt;");
}
