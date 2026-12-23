import {html} from "hono/html";
import {OrderFormVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {attrs} from "../../cross/htmlrender/infra/attrs";
import {t} from "../../cross/htmlrender/infra/i18n";
import {eventName, nameIdUrl, orderApi} from "../../cross/htmlrender/app/api";

/**
 * The OrderForm route: one table's order form. The inputs carry the Field constraints (`type` too), so the browser
 * blocks a submit it can tell is invalid. Submitting POSTs to OrderActionReceiver.place; nothing is swapped
 * (`hx-swap="none"`):
 * - 204 + HX-Trigger OrderPlaced: the wrapper re-fetches an empty form. htmx fires the event on the form, so it
 *   bubbles to this wrapper only; the other tables' forms keep what is typed in them.
 * - 400 or 409 problem details: the form-problems extension shows each violation on its field, any other text in
 *   `[data-form-problems]`. The input stays as typed.
 */
export const OrderForm = (vm: OrderFormVM): HtmlResult => html`
	<div
		class="block"
		hx-get="${nameIdUrl("OrderForm", vm.table)}"
		hx-trigger="${eventName("OrderPlaced")}"
		hx-swap="outerHTML"
	>
		<form hx-post="${orderApi.place(vm.table)}" hx-swap="none">
			<div class="field is-grouped">
				<div class="control is-expanded">
					<label class="label" for="order-item-${vm.table}">${t("order.form.item")}</label>
					<input id="order-item-${vm.table}" class="input" name="item" ${attrs(vm.constraints.item)}>
				</div>
				<div class="control">
					<label class="label" for="order-quantity-${vm.table}">${t("order.form.quantity")}</label>
					<input id="order-quantity-${vm.table}" class="input" name="quantity" ${attrs(vm.constraints.quantity)}>
				</div>
			</div>
			<p class="help is-danger" data-form-problems></p>
			<div class="field">
				<div class="control">
					<button type="submit" class="button is-primary">${t("order.form.submit")}</button>
				</div>
			</div>
		</form>
	</div>
`;
