import {html} from "hono/html";
import {KitchenPageVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {t} from "../../cross/htmlrender/infra/i18n";
import {KitchenOrders} from "./kitchen-orders";

/** The KitchenPage route: the orders the kitchen works on, under its heading. */
export const KitchenPage = (vm: KitchenPageVM): HtmlResult => html`
	<h1 class="title">${t("order.kitchen.title")}</h1>
	${KitchenOrders(vm.orders)}
`;
