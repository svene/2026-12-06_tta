import {html} from "hono/html";
import {PendingBookingsVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {t} from "../../cross/htmlrender/infra/i18n";
import {eventName, nameUrl} from "../../cross/htmlrender/app/api";
import {PendingBooking} from "./pending-booking";

/**
 * The PendingBookings route: the requests the restaurant has not decided yet, each waiting for its decision.
 * Re-fetches itself when a reservation was accepted (HX-Trigger of the request action, and pushed, so the page that
 * asked fetches twice and every other page once) and when the channel opens
 * (ChannelOpened, so a page catches up on what it missed); a decided request is gone from it then. `hx-sync="this:queue
 * last"` keeps one waiting re-fetch; the swap is `outerMorph`, which keeps the element and with it that re-fetch
 * (`outerHTML` would remove both with the first answer).
 */
export const PendingBookings = (vm: PendingBookingsVM): HtmlResult => html`
	<div
		id="pending-bookings"
		class="box"
		hx-get="${nameUrl("PendingBookings")}"
		hx-trigger="${eventName("ReservationAccepted")} from:body, ${eventName("ChannelOpened")} from:body"
		hx-swap="outerMorph"
		hx-sync="this:queue last"
	>
		${vm.items.length
			? vm.items.map((item) => PendingBooking(item))
			: html`<p class="has-text-grey">${t("reservation.pending.empty")}</p>`}
	</div>
`;
