import {html} from "hono/html";
import {ReservationPageVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {ReservationList} from "./reservation-list";
import {ReservationForm} from "./reservation-form";

/** The ReservationPage route: the table reservation, composed of the two components, under the restaurant's heading. */
export const ReservationPage = (vm: ReservationPageVM): HtmlResult => html`
	<h1 class="title">Restaurant</h1>
	<h2 class="subtitle">Table reservation</h2>
	<div class="columns">
		<div class="column is-half">${ReservationForm(vm.form)}</div>
		<div class="column is-half">${ReservationList(vm.list)}</div>
	</div>
`;
