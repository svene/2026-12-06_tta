import {RouteDefinition} from "../infra/route-types";
import {nameIdUrl, nameUrl} from "./api";
import {UiRouteName} from "../generated/types/vm-types";
import {RestaurantPage} from "../../../feature/reservation/restaurant-page";
import {ReservationForm} from "../../../feature/reservation/reservation-form";
import {PendingBookings} from "../../../feature/reservation/pending-bookings";
import {PendingBooking} from "../../../feature/reservation/pending-booking";
import {OccupiedTables} from "../../../feature/reservation/occupied-tables";
import {TablesPage} from "../../../feature/reservation/tables-page";
import {TableOrders} from "../../../feature/order/table-orders";
import {OrderForm} from "../../../feature/order/order-form";
import {TableOrderList} from "../../../feature/order/table-order-list";
import {KitchenPage} from "../../../feature/order/kitchen-page";
import {KitchenOrders} from "../../../feature/order/kitchen-orders";

/**
 * Every component route: the URL a template uses in `hx-get`, and the template that renders the route's view model.
 *
 * `satisfies Record<UiRouteName, RouteDefinition>` checks the keys against the Java UiRouteName enum (generated into
 * vm-types.d.ts), so a missing or misspelled route breaks `tsc --noEmit`.
 */
export const routes = {
	RestaurantPage: {url: () => nameUrl("RestaurantPage"), render: RestaurantPage},
	ReservationForm: {url: () => nameUrl("ReservationForm"), render: ReservationForm},
	PendingBookings: {url: () => nameUrl("PendingBookings"), render: PendingBookings},
	PendingBooking: {url: (id: number) => nameIdUrl("PendingBooking", id), render: PendingBooking},
	OccupiedTables: {url: () => nameUrl("OccupiedTables"), render: OccupiedTables},
	TablesPage: {url: () => nameUrl("TablesPage"), render: TablesPage},
	TableOrders: {url: (table: number) => nameIdUrl("TableOrders", table), render: TableOrders},
	OrderForm: {url: (table: number) => nameIdUrl("OrderForm", table), render: OrderForm},
	TableOrderList: {url: (table: number) => nameIdUrl("TableOrderList", table), render: TableOrderList},
	KitchenPage: {url: () => nameUrl("KitchenPage"), render: KitchenPage},
	KitchenOrders: {url: () => nameUrl("KitchenOrders"), render: KitchenOrders},
} satisfies Record<UiRouteName, RouteDefinition>;
