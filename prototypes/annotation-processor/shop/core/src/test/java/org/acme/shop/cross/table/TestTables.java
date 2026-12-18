package org.acme.shop.cross.table;

import org.acme.shop.cross.event.RecordingEvent;

import java.util.List;

/** {@link TableHandler}s for unit tests of the slices that use it, without the CDI container. */
public final class TestTables {

    private TestTables() {
    }

    /** A TableHandler whose {@link TableFreed} events are added to {@code freed} instead of going to observers. */
    public static TableHandler recordingFreed(List<TableFreed> freed) {
        TableHandler tables = new TableHandler();
        tables.tableFreed = new RecordingEvent<>(freed);
        return tables;
    }
}
