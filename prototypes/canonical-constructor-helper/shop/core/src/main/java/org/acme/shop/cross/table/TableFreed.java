package org.acme.shop.cross.table;

/**
 * The CDI event {@link TableHandler#free} fires once the guests have left a table. Lets feature slices react (e.g. the
 * order slice removes that table's orders) without cross knowing about them.
 */
public record TableFreed(int number) {
}
