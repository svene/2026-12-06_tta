import {html} from "hono/html";
import {ReservationFormVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {attrs} from "../../cross/htmlrender/infra/attrs";
import {t} from "../../cross/htmlrender/infra/i18n";
import {eventName, reservationApi, nameUrl} from "../../cross/htmlrender/app/api";

/**
 * The ReservationForm route. The inputs carry the Field constraints (`type` too), so the browser blocks a submit it
 * can tell is invalid. Submitting POSTs to ReservationActionReceiver.request; nothing is swapped (`hx-swap="none"`):
 * - 204 + HX-Trigger ReservationAccepted: the wrapper re-fetches an empty form on the event, which bubbles up from the
 *   form. Not `from:body`: the event is pushed there too, and another page's request must not clear what is typed here.
 * - 400 problem details: the form-problems extension shows each violation on its field, any other text in
 *   `[data-form-problems]`. The input stays as typed.
 */
export const ReservationForm = (vm: ReservationFormVM): HtmlResult => html`
	<div
		class="box"
		hx-get="${nameUrl("ReservationForm")}"
		hx-trigger="${eventName("ReservationAccepted")}"
		hx-swap="outerHTML"
		hx-sync="this:queue last"
	>
		<form hx-post="${reservationApi.request()}" hx-swap="none">
			<div class="field">
				<label class="label" for="reservation-name">${t("reservation.form.name")}</label>
				<div class="control">
					<input id="reservation-name" class="input" name="name" ${attrs(vm.constraints.name)}>
				</div>
			</div>
			<div class="field">
				<label class="label" for="reservation-persons">${t("reservation.form.persons")}</label>
				<div class="control">
					<input id="reservation-persons" class="input" name="persons" ${attrs(vm.constraints.persons)}>
				</div>
			</div>
			<p class="help is-danger" data-form-problems></p>
			<div class="field">
				<div class="control">
					<button type="submit" class="button is-primary">${t("reservation.form.submit")}</button>
				</div>
			</div>
		</form>
	</div>
`;
