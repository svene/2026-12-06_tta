import {RouteDefinition} from "../infra/route-types";
import {nameUrl, UiRouteName, VmOf} from "../infra/spec";
import {ReservationPage} from "../../../feature/reservation/reservation-page";
import {ReservationList} from "../../../feature/reservation/reservation-list";
import {ReservationForm} from "../../../feature/reservation/reservation-form";
import {FrontendDemoPage} from "../../../feature/frontenddemo/frontend-demo-page";
import {FrontendDemoForm} from "../../../feature/frontenddemo/frontend-demo-form";
import {FrontendDemoNotice} from "../../../feature/frontenddemo/frontend-demo-notice";

/**
 * Every component route: the URL a template uses in `hx-get`, and the template that renders the route's view model.
 *
 * `satisfies Record<UiRouteName, RouteDefinition>` checks the keys against the route names of the spec
 * (inbound-http-json-vm.yaml, the `route` consts of the Envelopes), so a missing or misspelled route breaks the type
 * check. `{[R in UiRouteName]: …}` checks each template against its route's view model.
 */
export const routes = {
	ReservationPage: {url: () => nameUrl("ReservationPage"), render: ReservationPage},
	ReservationList: {url: () => nameUrl("ReservationList"), render: ReservationList},
	ReservationForm: {url: () => nameUrl("ReservationForm"), render: ReservationForm},
	FrontendDemoPage: {url: () => nameUrl("FrontendDemoPage"), render: FrontendDemoPage},
	FrontendDemoForm: {url: () => nameUrl("FrontendDemoForm"), render: FrontendDemoForm},
	FrontendDemoNotice: {url: () => nameUrl("FrontendDemoNotice"), render: FrontendDemoNotice},
} satisfies Record<UiRouteName, RouteDefinition> & {[R in UiRouteName]: {render: (vm: VmOf<R>) => unknown}};
