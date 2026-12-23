package org.acme.shop.cross.table;

/** No table has this number. The JSON API answers 404. */
public class UnknownTable extends RuntimeException {

    private final int number;

    public UnknownTable(int number) {
        super("no table " + number);
        this.number = number;
    }

    public int number() {
        return number;
    }
}
