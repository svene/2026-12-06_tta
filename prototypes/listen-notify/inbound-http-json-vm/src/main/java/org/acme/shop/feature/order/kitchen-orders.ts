import {html} from "hono/html";
import {KitchenOrdersVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {eventName, nameUrl} from "../../cross/htmlrender/app/api";
import {formatNumber, t} from "../../cross/htmlrender/infra/i18n";
import {statusText} from "./order-texts";

/**
 * The KitchenOrders route: every order with its table and status. Re-fetches itself when an order was placed
 * (HX-Trigger of the place action, pushed to the other pages), when guests left (their orders go) and when the channel opens (ChannelOpened, so a page catches up on what it missed).
 * Several of these can come close together: `hx-sync="this:queue last"` keeps one waiting re-fetch, with the values of
 * the latest event, instead of the first one's.
 * The swap is `outerMorph`, not `outerHTML`: morphing keeps the element, and with it the re-fetch waiting in its
 * `hx-sync` queue; `outerHTML` would remove both with the first answer.
 */
export const KitchenOrders = (vm: KitchenOrdersVM): HtmlResult => html`
	<div
		id="kitchen-orders"
		class="box"
		hx-get="${nameUrl("KitchenOrders")}"
		hx-trigger="${eventName("OrderPlaced")} from:body, ${eventName("GuestsLeft")} from:body, ${eventName("ChannelOpened")} from:body"
		hx-swap="outerMorph"
		hx-sync="this:queue last"
	>
		${vm.items.length
			? html`
				<table class="table is-fullwidth is-striped">
					<thead><tr><th>${t("order.kitchen.table")}</th><th>${t("order.kitchen.item")}</th><th>${t("order.kitchen.status")}</th></tr></thead>
					<tbody>
						${vm.items.map((line) => html`
							<tr id="kitchen-order-${line.id}"><td>${formatNumber(line.table)}</td><td>${t("order.kitchen.line", {quantity: line.quantity, item: line.item})}</td><td>${statusText(line.status)}</td></tr>
						`)}
					</tbody>
				</table>
			`
			: html`<p class="has-text-grey">${t("order.kitchen.empty")}</p>`}
	</div>
`;
