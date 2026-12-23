import {html} from "hono/html";
import {RestaurantPageVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {t} from "../../cross/htmlrender/infra/i18n";
import {ReservationForm} from "./reservation-form";
import {PendingBookings} from "./pending-bookings";
import {OccupiedTables} from "./occupied-tables";

/**
 * The RestaurantPage route: the reservation form and the requests still waiting, and below them the occupied tables,
 * each with its orders.
 */
export const RestaurantPage = (vm: RestaurantPageVM): HtmlResult => html`
	<h1 class="title">${t("reservation.restaurant.title")}</h1>
	<h2 class="subtitle">${t("reservation.restaurant.subtitle")}</h2>
	<div class="columns">
		<div class="column is-half">${ReservationForm(vm.form)}</div>
		<div class="column is-half">${PendingBookings(vm.pending)}</div>
	</div>
	<h2 class="title is-4">${t("reservation.restaurant.occupied")}</h2>
	${OccupiedTables(vm.occupied)}
`;
