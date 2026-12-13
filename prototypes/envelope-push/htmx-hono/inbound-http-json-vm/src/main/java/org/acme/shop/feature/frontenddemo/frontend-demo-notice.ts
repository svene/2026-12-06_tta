import {html} from "hono/html";
import {FrontendDemoNoticeVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";

/** The FrontendDemoNotice route: what the page shows after a successful submit, in its notice placeholder. */
export const FrontendDemoNotice = (vm: FrontendDemoNoticeVM): HtmlResult => html`
	<div class="notification is-success" role="status">${vm.text}</div>
`;
