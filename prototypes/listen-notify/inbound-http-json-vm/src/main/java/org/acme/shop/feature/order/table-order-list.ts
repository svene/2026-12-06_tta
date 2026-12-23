import {html} from "hono/html";
import {TableOrderListVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {eventName, nameIdUrl} from "../../cross/htmlrender/app/api";
import {t} from "../../cross/htmlrender/infra/i18n";
import {orderLineText} from "./order-texts";

/**
 * The TableOrderList route: one table's orders, "2× Pasta in the kitchen". Re-fetches itself when an order was placed
 * (HX-Trigger of the place action, pushed to the other pages) and when the channel opens (ChannelOpened, so a page catches up on what it missed).
 * Several of these can come close together: `hx-sync="this:queue last"` keeps one waiting re-fetch, with the values of
 * the latest event, instead of the first one's.
 * The swap is `outerMorph`, not `outerHTML`: morphing keeps the element, and with it the re-fetch waiting in its
 * `hx-sync` queue; `outerHTML` would remove both with the first answer.
 */
export const TableOrderList = (vm: TableOrderListVM): HtmlResult => html`
	<div
		id="table-order-list-${vm.table}"
		class="block content"
		hx-get="${nameIdUrl("TableOrderList", vm.table)}"
		hx-trigger="${eventName("OrderPlaced")} from:body, ${eventName("ChannelOpened")} from:body"
		hx-swap="outerMorph"
		hx-sync="this:queue last"
	>
		${vm.items.length
			? html`<ul>${vm.items.map((line) => html`<li>${orderLineText(line)}</li>`)}</ul>`
			: html`<p class="has-text-grey">${t("order.list.empty")}</p>`}
	</div>
`;
