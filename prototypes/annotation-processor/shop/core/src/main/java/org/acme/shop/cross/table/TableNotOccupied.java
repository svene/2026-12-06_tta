package org.acme.shop.cross.table;

/** The table exists but nobody sits there, so it takes no orders and nobody can leave it. The JSON API answers 409. */
public class TableNotOccupied extends RuntimeException {

    private final int number;

    public TableNotOccupied(int number) {
        super("table " + number + " is not occupied");
        this.number = number;
    }

    public int number() {
        return number;
    }
}
