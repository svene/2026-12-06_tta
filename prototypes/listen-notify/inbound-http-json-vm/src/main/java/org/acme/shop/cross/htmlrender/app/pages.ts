import {uiPages} from "../generated/types/ui-pages";
import type {PlainCode} from "../infra/translator";
import type {UiPage, UiRouteName} from "../generated/types/vm-types";

/**
 * One page: its Page URL, its title, and the Component routes, with their queries, whose envelopes make it up. The
 * title is a Message code of en.json, so a misspelt one breaks `tsc --noEmit`.
 */
export type PageEntry = {path: string; title: PlainCode; routes: readonly {name: UiRouteName; query?: string}[]};

/**
 * The Page table, generated from the Java enum `UiPage`, in its order; the first is the default page. The browser fills
 * the shell from it (infra/page-table.ts): the Menu, the page of the URL and its title. A page or route renamed in Java
 * breaks `tsc --noEmit` here.
 */
export const pages = uiPages satisfies Record<UiPage, PageEntry>;
