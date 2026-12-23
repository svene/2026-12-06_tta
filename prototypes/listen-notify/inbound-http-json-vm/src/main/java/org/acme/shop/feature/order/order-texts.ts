import {t} from "../../cross/htmlrender/infra/i18n";

/** The status of an order in words: `sent` is on its way to the kitchen, `in_kitchen` has arrived there. */
export const statusText = (status: string): string =>
	status === "sent" ? t("order.status.sent") : t("order.status.inKitchen");

/** One line of a table's orders with its status, "2× Pizza in the kitchen": one Message code per status. */
export const orderLineText = (line: {quantity: number; item: string; status: string}): string =>
	line.status === "sent"
		? t("order.list.sent", {quantity: line.quantity, item: line.item})
		: t("order.list.inKitchen", {quantity: line.quantity, item: line.item});
