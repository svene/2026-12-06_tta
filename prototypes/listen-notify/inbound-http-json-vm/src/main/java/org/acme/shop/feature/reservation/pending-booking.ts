import {html} from "hono/html";
import {PendingBookingVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {eventName, nameIdUrl, nameUrl} from "../../cross/htmlrender/app/api";
import {t} from "../../cross/htmlrender/infra/i18n";
import {guestsText} from "./reservation-texts";

/**
 * The PendingBooking route: one request, by its state.
 * - waiting: re-fetches itself when the server pushes ReservationConfirmed with its id (the request was decided, either
 *   way), and every 2 s, which shows how long it waits and catches a signal that got lost. Waiting is state on the
 *   server, so a reload shows it too.
 * - confirmed: no text; it re-fetches the occupied tables once, where the guests now show, also after a lost signal.
 * - declined: says no table was free; the next re-fetch of the list drops it.
 * Only the waiting row has an `hx-trigger` that repeats, so the swap of a decided one ends the polling.
 */
export const PendingBooking = (vm: PendingBookingVM): HtmlResult => {
	switch (vm.state) {
		case "waiting":
			return html`
				<p
					id="pending-booking-${vm.id}"
					class="block"
					data-booking-state="waiting"
					hx-get="${nameIdUrl("PendingBooking", vm.id)}"
					hx-trigger="every 2s, ${eventName("ReservationConfirmed")}[detail.id=='${vm.id}'] from:body"
					hx-swap="outerMorph"
					hx-sync="this:queue last"
				>${t("reservation.pending.waiting", {guests: guestsText(vm.name, vm.persons), seconds: vm.waitingSeconds})}</p>
			`;
		case "confirmed":
			return html`
				<div
					id="pending-booking-${vm.id}"
					hidden
					data-booking-state="confirmed"
					hx-get="${nameUrl("OccupiedTables")}"
					hx-trigger="load"
					hx-target="#occupied-tables"
					hx-swap="outerMorph"
				></div>
			`;
		default:
			return html`
				<p id="pending-booking-${vm.id}" class="notification is-warning" data-booking-state="declined">${t("reservation.pending.declined", {persons: vm.persons})}</p>
			`;
	}
};
