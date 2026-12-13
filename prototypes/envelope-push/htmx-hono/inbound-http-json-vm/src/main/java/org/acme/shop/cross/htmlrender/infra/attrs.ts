import {raw} from "hono/html";
import {HtmlEscapedString} from "hono/utils/html";

const NAME = /^[a-z][a-z0-9-]*$/;

/**
 * Field constraints as input attributes: `<input name="persons" ${attrs(vm.constraints.persons)}>`. The only place that
 * writes attributes from data: each name must be a plain attribute name, each value is escaped, so a view model can
 * neither break out of the tag nor add an event handler. A missing map writes nothing.
 */
export function attrs(attributes: Record<string, string> | undefined): HtmlEscapedString {
	const parts: string[] = [];
	for (const [name, value] of Object.entries(attributes ?? {})) {
		if (!NAME.test(name) || name.startsWith("on")) throw new Error(`not an input attribute: ${name}`);
		parts.push(`${name}="${escape(value)}"`);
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
