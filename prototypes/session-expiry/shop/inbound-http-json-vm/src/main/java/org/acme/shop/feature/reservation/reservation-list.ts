import {html} from "hono/html";
import {ReservationListVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {eventName, nameUrl} from "../../cross/htmlrender/app/api";

/** The ReservationList route. Re-fetches itself whenever a reservation was accepted (HX-Trigger of the accept action). */
export const ReservationList = (vm: ReservationListVM): HtmlResult => html`
	<div
		class="box content"
		hx-get="${nameUrl("ReservationList")}"
		hx-trigger="${eventName("ReservationAccepted")} from:body"
		hx-swap="outerHTML"
	>
		${vm.items.length
			? html`<ul>${vm.items.map((item) => html`<li>${item.name}: table for ${item.persons}</li>`)}</ul>`
			: html`<p class="has-text-grey">No table reservations yet.</p>`}
	</div>
`;
