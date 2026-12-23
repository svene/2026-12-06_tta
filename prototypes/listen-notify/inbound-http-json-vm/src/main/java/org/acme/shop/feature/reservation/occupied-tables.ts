import {html} from "hono/html";
import {OccupiedTablesVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {t} from "../../cross/htmlrender/infra/i18n";
import {eventName, nameIdUrl, nameUrl, reservationApi} from "../../cross/htmlrender/app/api";
import {tableText} from "./reservation-texts";

/**
 * The OccupiedTables route: each table somebody sits at, its guests on the left; on the right the table's orders (the
 * order slice's TableOrders route, loaded by name) and "Guests leave". Re-fetches itself when guests left (HX-Trigger
 * of the leave action) and when a request was decided (ReservationConfirmed, pushed).
 * A re-fetch leaves the orders alone (`hx-morph-skip-children`), so text typed into an order form stays; the order list
 * re-fetches itself. The id names the booking, not the table: new guests at a table get a new form and their own list.
 * "Guests leave" POSTs to ReservationActionReceiver.leave; nothing is swapped (`hx-swap="none"`):
 * - 204 + HX-Trigger GuestsLeft: this list re-fetches without the table.
 * - 409 problem details (nobody sits there any more): shown in `[data-form-problems]`.
 * Fetches again on `ChannelOpened` too (catch-up) with `hx-sync="this:queue last"`; the swap is `outerMorph`, which keeps
 * the element and with it the re-fetch waiting in its queue.
 */
export const OccupiedTables = (vm: OccupiedTablesVM): HtmlResult => html`
	<div
		id="occupied-tables"
		hx-get="${nameUrl("OccupiedTables")}"
		hx-trigger="${eventName("GuestsLeft")} from:body, ${eventName("ReservationConfirmed")} from:body, ${eventName("ChannelOpened")} from:body"
		hx-swap="outerMorph"
		hx-sync="this:queue last"
	>
		${vm.items.length
			? vm.items.map((table) => html`
				<div id="table-${table.number}" class="box">
					<div class="columns">
						<div class="column is-one-third">
							<p class="has-text-weight-semibold">${tableText(table)}</p>
						</div>
						<div class="column">
							<div id="orders-of-booking-${table.booking}" hx-morph-skip-children>
								<div hx-get="${nameIdUrl("TableOrders", table.number)}" hx-trigger="load" hx-swap="outerHTML"></div>
							</div>
							<form hx-post="${reservationApi.leave(table.number)}" hx-swap="none">
								<p class="help is-danger" data-form-problems></p>
								<button type="submit" class="button is-light">${t("reservation.occupied.leave")}</button>
							</form>
						</div>
					</div>
				</div>
			`)
			: html`<p class="has-text-grey">${t("reservation.occupied.empty")}</p>`}
	</div>
`;
