package org.acme.shop.cross.table;

/**
 * A table and who sits there: {@code guest} is the name of the booking that occupies it, {@code null} while the table
 * is free; {@code persons} is then 0.
 */
public record TableState(Table table, String guest, int persons) {

    public boolean occupied() {
        return guest != null;
    }
}
