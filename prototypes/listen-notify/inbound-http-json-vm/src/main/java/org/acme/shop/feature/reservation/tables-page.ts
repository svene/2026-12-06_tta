import {html} from "hono/html";
import {BookingRowVM, TablesPageVM} from "../../cross/htmlrender/generated/types/vm-types";
import {HtmlResult} from "../../cross/htmlrender/infra/route-types";
import {formatDate, t} from "../../cross/htmlrender/infra/i18n";
import {guestsText, tableText} from "./reservation-texts";

/** The TablesPage route: the five tables with who sits there, and every reservation request with what became of it. */
export const TablesPage = (vm: TablesPageVM): HtmlResult => html`
	<h1 class="title">${t("reservation.tables.title")}</h1>
	<div class="columns">
		<div class="column is-half">
			<h2 class="title is-4">${t("reservation.tables.tables")}</h2>
			<ul id="tables" class="box">
				${vm.tables.map((table) => html`<li id="tables-row-${table.number}">${tableText(table)}</li>`)}
			</ul>
		</div>
		<div class="column is-half">
			<h2 class="title is-4">${t("reservation.tables.reservations")}</h2>
			${vm.history.length
				? html`
					<table id="reservation-history" class="table is-fullwidth is-striped">
						<thead><tr><th>${t("reservation.tables.requested")}</th><th>${t("reservation.tables.reservation")}</th></tr></thead>
						<tbody>
							${vm.history.map((row) => html`<tr><td>${timeText(row.requestedAt)}</td><td>${historyText(row)}</td></tr>`)}
						</tbody>
					</table>
				`
				: html`<p class="has-text-grey">${t("reservation.tables.empty")}</p>`}
		</div>
	</div>
`;

/** The time of day, "7:04:12 PM". */
const timeText = (iso: string): string => formatDate(iso, {timeStyle: "medium"});

/**
 * What became of a request, one Message code per status. The status says which of the nullable fields are there (see
 * BookingRowVM.java).
 */
const historyText = (row: BookingRowVM): string => {
	const guests = guestsText(row.name, row.persons);
	switch (row.status) {
		case "pending":
			return t("reservation.history.pending", {guests});
		case "confirmed":
			return t("reservation.history.confirmed", {guests, table: row.table!, since: row.decidedAt!});
		case "declined":
			return t("reservation.history.declined", {guests, at: row.decidedAt!});
		default:
			return t("reservation.history.ended", {guests, table: row.table!, from: row.decidedAt!, to: row.endedAt!});
	}
};
