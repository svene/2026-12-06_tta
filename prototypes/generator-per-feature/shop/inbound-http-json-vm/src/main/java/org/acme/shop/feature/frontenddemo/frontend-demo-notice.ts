import {html} from "hono/html";
import {VmOf} from "../../cross/htmlrender/infra/spec";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";

/** The FrontendDemoNotice route: what the page shows after a successful submit, in its notice placeholder. */
export const FrontendDemoNotice = (vm: VmOf<"FrontendDemoNotice">): HtmlResult => html`
	<div class="notification is-success" role="status">${vm.text}</div>
`;
