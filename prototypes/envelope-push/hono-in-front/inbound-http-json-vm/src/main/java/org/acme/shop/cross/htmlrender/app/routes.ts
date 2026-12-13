import {RouteDefinition} from "../infra/route-types";
import {nameUrl} from "./api";
import {UiRouteName} from "../generated/types/vm-types";
import {ReservationPage} from "../../../feature/reservation/reservation-page";
import {ReservationList} from "../../../feature/reservation/reservation-list";
import {ReservationForm} from "../../../feature/reservation/reservation-form";
import {FrontendDemoPage} from "../../../feature/frontenddemo/frontend-demo-page";
import {FrontendDemoForm} from "../../../feature/frontenddemo/frontend-demo-form";
import {FrontendDemoNotice} from "../../../feature/frontenddemo/frontend-demo-notice";

/**
 * Every component route: the URL a template uses in `hx-get`, and the template that renders the route's view model.
 *
 * `satisfies Record<UiRouteName, RouteDefinition>` checks the keys against the Java UiRouteName enum (generated into
 * vm-types.d.ts), so a missing or misspelled route breaks `tsc --noEmit`.
 */
export const routes = {
	ReservationPage: {url: () => nameUrl("ReservationPage"), render: ReservationPage},
	ReservationList: {url: () => nameUrl("ReservationList"), render: ReservationList},
	ReservationForm: {url: () => nameUrl("ReservationForm"), render: ReservationForm},
	FrontendDemoPage: {url: () => nameUrl("FrontendDemoPage"), render: FrontendDemoPage},
	FrontendDemoForm: {url: () => nameUrl("FrontendDemoForm"), render: FrontendDemoForm},
	FrontendDemoNotice: {url: () => nameUrl("FrontendDemoNotice"), render: FrontendDemoNotice},
} satisfies Record<UiRouteName, RouteDefinition>;
