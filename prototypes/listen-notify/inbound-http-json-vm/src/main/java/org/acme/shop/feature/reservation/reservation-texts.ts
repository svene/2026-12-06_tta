import {t} from "../../cross/htmlrender/infra/i18n";

/** "Smith, 1 person", "Smith, 2 persons". */
export const guestsText = (name: string, persons: number): string => t("reservation.table.guests", {name, persons});

/** "Table 3 (4 seats): Miller, 3 persons", or "Table 1 (2 seats): free" without a name. */
export const tableText = (table: {number: number; seats: number; name: string | null; persons: number}): string =>
	table.name === null
		? t("reservation.table.free", {number: table.number, seats: table.seats})
		: t("reservation.table.occupied", {number: table.number, seats: table.seats, guests: guestsText(table.name, table.persons)});
