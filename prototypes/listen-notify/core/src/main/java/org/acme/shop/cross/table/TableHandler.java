package org.acme.shop.cross.table;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.Optional;

/**
 * The restaurant's tables, shared by the feature slices: numbered 1 to 5, and who sits at each. Stored through
 * {@link TableSPI}, so every replica sees the same tables.
 */
@ApplicationScoped
public class TableHandler {

    private static final Logger LOG = Logger.getLogger(TableHandler.class);

    @Inject
    TableSPI tables;

    @Inject
    Event<TableFreed> tableFreed;

    /** Every table with who sits there, by number. */
    public List<TableState> tables() {
        return tables.all();
    }

    /** The table with this number; throws {@link UnknownTable} if there is none. */
    public TableState table(int number) {
        return tables.find(number).orElseThrow(() -> new UnknownTable(number));
    }

    /** Seats the guests at the smallest free table with enough seats; empty if no free table fits. */
    public Optional<Table> occupySmallestFree(String guest, int persons) {
        Optional<Table> chosen = tables.occupySmallestFree(guest, persons);
        chosen.ifPresentOrElse(
            table -> LOG.infof("TABLE_OCCUPIED table=%d guest=%s persons=%d", table.number(), guest, persons),
            () -> LOG.infof("TABLE_NONE_FREE guest=%s persons=%d", guest, persons));
        return chosen;
    }

    /** Throws {@link UnknownTable} if there is no table with this number. */
    public boolean isOccupied(int number) {
        return table(number).occupied();
    }

    /**
     * The guests have left: the table is free again, and {@link TableFreed} is fired. Throws {@link UnknownTable} or
     * {@link TableNotOccupied}.
     */
    public void free(int number) {
        table(number);
        if (!tables.free(number)) {
            throw new TableNotOccupied(number);
        }
        LOG.infof("TABLE_FREED table=%d", number);
        tableFreed.fire(new TableFreed(number));
    }
}
