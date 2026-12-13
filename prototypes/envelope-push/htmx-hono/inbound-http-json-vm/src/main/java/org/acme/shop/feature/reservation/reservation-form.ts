import {html} from "hono/html";
import {ReservationFormVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {attrs} from "../../cross/htmlrender/infra/attrs";
import {eventName, reservationApi, nameUrl} from "../../cross/htmlrender/app/api";

/**
 * The ReservationForm route. The inputs carry the Field constraints (`type` too), so the browser blocks a submit it
 * can tell is invalid. Submitting POSTs to ReservationActionReceiver.accept; nothing is swapped (`hx-swap="none"`):
 * - 204 + HX-Trigger ReservationAccepted: the wrapper re-fetches an empty form on the event.
 * - 400 problem details: the form-problems extension shows each violation on its field, any other text in
 *   `[data-form-problems]`. The input stays as typed.
 */
export const ReservationForm = (vm: ReservationFormVM): HtmlResult => html`
	<div
		class="box"
		hx-get="${nameUrl("ReservationForm")}"
		hx-trigger="${eventName("ReservationAccepted")} from:body"
		hx-swap="outerHTML"
	>
		<form hx-post="${reservationApi.accept()}" hx-swap="none">
			<div class="field">
				<label class="label" for="reservation-name">Name</label>
				<div class="control">
					<input id="reservation-name" class="input" name="name" ${attrs(vm.constraints.name)}>
				</div>
			</div>
			<div class="field">
				<label class="label" for="reservation-persons">Persons</label>
				<div class="control">
					<input id="reservation-persons" class="input" name="persons" ${attrs(vm.constraints.persons)}>
				</div>
			</div>
			<p class="help is-danger" data-form-problems></p>
			<div class="field">
				<div class="control">
					<button type="submit" class="button is-primary">Reserve table</button>
				</div>
			</div>
		</form>
	</div>
`;
