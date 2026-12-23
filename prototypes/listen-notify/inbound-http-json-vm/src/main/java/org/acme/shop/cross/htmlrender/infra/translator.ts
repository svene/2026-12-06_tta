import {MessageFormat} from "messageformat";
import {DraftFunctions, type MessageFunctionContext, type MessageValue} from "messageformat/functions";
import type {MessageCode, MessageParams} from "../generated/types/message-codes";

/** What the templates use, through the functions of infra/i18n.ts. All of it answers plain text, never HTML. */
export interface Translator {
	/** The text of a Message code of en.json. The compiler checks the code and its parameters. */
	t<C extends MessageCode>(code: C, ...params: ParamsOf<C>): string;
	/** The text of a code from the server, which the compiler can't know; without one, `english`, else the code. */
	translate(code: string, params?: Record<string, unknown>, english?: string): string;
	/** `1234` as "1,234". */
	formatNumber(n: number, options?: Intl.NumberFormatOptions): string;
	/** An ISO 8601 instant as a date, or, with `{timeStyle: "medium"}`, as a time of day, "7:04:12 PM". */
	formatDate(iso: string, options?: Intl.DateTimeFormatOptions): string;
}

/** A message without parameters takes none, one with parameters needs them. */
export type ParamsOf<C extends MessageCode> = {} extends MessageParams[C] ? [] : [MessageParams[C]];

/** A Message code whose message takes no parameters, as a Page title is: `t(title)` needs nothing else. */
export type PlainCode = {[C in MessageCode]: {} extends MessageParams[C] ? C : never}[MessageCode];

/**
 * Translates with one Message catalog.
 *
 * @param messages the catalog: Message code -> message in MessageFormat 2
 * @param formatTag the language, with its region, that formats numbers, dates and the messages' parameters
 */
export function createTranslator(messages: Record<string, string>, formatTag: string): Translator {
	// Parsing costs more than formatting, and a page shows few of the messages: each is parsed when first used.
	const parsed = new Map<string, MessageFormat<string>>();

	function translate(code: string, params: Record<string, unknown> = {}, english?: string): string {
		if (!Object.hasOwn(messages, code)) return english ?? code;
		let message = parsed.get(code);
		if (!message) {
			// Isolation would wrap each parameter in invisible characters, which searching and tests trip over.
			message = new MessageFormat<string>(formatTag, messages[code], {functions, bidiIsolation: "none"});
			parsed.set(code, message);
		}
		// A missing parameter shows as {$name}.
		return message.format(params, (error) => console.warn(`i18n: ${code}: ${(error as Error).message}`));
	}

	return {
		t: (code, ...params) => translate(code, params[0]),
		translate,
		formatNumber: (n, options) => new Intl.NumberFormat(formatTag, options).format(n),
		formatDate: (iso, options) => new Intl.DateTimeFormat(formatTag, options).format(new Date(iso)),
	};
}

const functions = {...DraftFunctions, duration};

/** `{$wait :duration}`: an ISO 8601 duration, `PT1H30M` as "1 hr, 30 min", or "1 hour, 30 minutes" with `style=long`. */
function duration(ctx: MessageFunctionContext, options: Record<string, unknown>, operand?: unknown): MessageValue<string> {
	const style = options.style === undefined ? undefined : String(options.style);
	// TypeScript's es2022 library does not know it; every browser has it since March 2025.
	const text: string = new (Intl as any).DurationFormat(ctx.locales, {style}).format(String(operand));
	return {type: "duration", toString: () => text};
}
