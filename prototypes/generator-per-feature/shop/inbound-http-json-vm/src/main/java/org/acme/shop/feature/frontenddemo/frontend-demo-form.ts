import {html} from "hono/html";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {attrs} from "../../cross/htmlrender/infra/attrs";
import {action, eventName, field, nameUrl, VmOf} from "../../cross/htmlrender/infra/spec";

/**
 * The FrontendDemoForm route. The inputs carry the Field constraints (`type` too), so the browser blocks a submit it
 * can tell is invalid. Submitting POSTs to FrontendDemoActionReceiver.submitEntry (`POST /frontend-demo/submit` in the
 * spec); nothing is swapped (`hx-swap="none"`):
 * - 204 + HX-Trigger FrontendDemoSubmitted: the wrapper re-fetches an empty form on the event, the notice shows.
 * - 400 problem details (a Field constraint, or "to after from", which only the server checks) and 409 (the name is
 *   taken, a Business rule): the form-problems extension shows each violation on its field. The input stays as typed.
 */
export const FrontendDemoForm = (vm: VmOf<"FrontendDemoForm">): HtmlResult => html`
	<div
		class="box"
		hx-get="${nameUrl("FrontendDemoForm")}"
		hx-trigger="${eventName("FrontendDemoSubmitted")} from:body"
		hx-swap="outerHTML"
	>
		<form hx-post="${action.post("/frontend-demo/submit")}" hx-swap="none">
			<div class="field">
				<label class="label" for="frontend-demo-name">Name</label>
				<div class="control">
					<input id="frontend-demo-name" class="input" name="${field("post", "/frontend-demo/submit", "name")}" ${attrs(vm.constraints.name)}>
				</div>
			</div>
			<div class="field">
				<label class="label" for="frontend-demo-quantity">Quantity</label>
				<div class="control">
					<input id="frontend-demo-quantity" class="input" name="${field("post", "/frontend-demo/submit", "quantity")}" ${attrs(vm.constraints.quantity)}>
				</div>
			</div>
			<div class="field">
				<label class="label" for="frontend-demo-from">From</label>
				<div class="control">
					<input id="frontend-demo-from" class="input" name="${field("post", "/frontend-demo/submit", "from")}" ${attrs(vm.constraints.from)}>
				</div>
			</div>
			<div class="field">
				<label class="label" for="frontend-demo-to">To</label>
				<div class="control">
					<input id="frontend-demo-to" class="input" name="${field("post", "/frontend-demo/submit", "to")}" ${attrs(vm.constraints.to)}>
				</div>
			</div>
			<p class="help is-danger" data-form-problems></p>
			<div class="field">
				<div class="control">
					<button type="submit" class="button is-primary">Submit</button>
				</div>
			</div>
		</form>
	</div>
`;
