import {html} from "hono/html";
import {FrontendDemoPageVM} from "../../cross/htmlrender/generated/types/vm-types";
import {eventName, frontendDemoApi, nameUrl} from "../../cross/htmlrender/app/api";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {FrontendDemoForm} from "./frontend-demo-form";

/**
 * The FrontendDemoPage route: how a form's errors reach the browser, in three sections.
 * - Field validation: the browser blocks what the Field constraints tell it; the server's 400 shows at the field.
 * - Rules across fields and Business rules: "to after from" (400 at `to`) and a taken name (409 at `name`), both
 *   checked on the server only. A success shows the notice (re-fetched on the event) and resets the form.
 * - Error banner: the Fail button's Action throws, the global mapper answers 500, and `#error-banner` shows it.
 */
export const FrontendDemoPage = (vm: FrontendDemoPageVM): HtmlResult => html`
	<h1 class="title">Frontend demo</h1>
	<h2 class="subtitle">How a form's errors reach the browser</h2>
	<div class="columns">
		<div class="column is-half">
			<section class="content">
				<h3>Field validation</h3>
				<p>
					The browser checks what the inputs say: a name of at most 20 characters, a quantity from 1 to 10, two
					dates. The server checks the same and answers 400; its verdict shows at the field.
				</p>
				<h3>Rules across fields and Business rules</h3>
				<p>
					Only the server knows these: <em>To</em> must be after <em>From</em> (400), and the name
					<code>taken</code> is already in use (409). Both show at their field. Nothing is stored.
				</p>
			</section>
			<div
				hx-get="${nameUrl("FrontendDemoNotice")}"
				hx-trigger="${eventName("FrontendDemoSubmitted")} from:body"
				hx-swap="innerHTML"
			></div>
			${FrontendDemoForm(vm.form)}
		</div>
		<div class="column is-half">
			<section class="content">
				<h3>Error banner</h3>
				<p>The Fail button's Action fails on the server. The answer is a 500, which the page shows in its error banner.</p>
			</section>
			<button type="button" class="button is-danger" hx-post="${frontendDemoApi.fail()}" hx-swap="none">Fail</button>
		</div>
	</div>
`;
