package org.acme.shop.cross.table;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The restaurant's tables, shared by the feature slices (cross, so reservations and orders both see them without
 * depending on each other): five fixed tables with 2, 2, 4, 4 and 6 seats, numbered 1 to 5, and who sits at each.
 * Its public methods are its inbound port. Kept in memory; a real slice would store them through an SPI.
 */
@ApplicationScoped
public class TableHandler {

    private static final Logger LOG = Logger.getLogger(TableHandler.class);

    private static final List<Table> TABLES = List.of(
        new Table(1, 2), new Table(2, 2), new Table(3, 4), new Table(4, 4), new Table(5, 6));

    /** Indexed by table number - 1; a free table holds a state with guest {@code null}. */
    private final List<TableState> states = new ArrayList<>(TABLES.stream().map(table -> new TableState(table, null, 0)).toList());

    @Inject
    Event<TableFreed> tableFreed;

    /** Every table with who sits there, by number. */
    public synchronized List<TableState> tables() {
        return List.copyOf(states);
    }

    /** The table with this number; throws {@link UnknownTable} if there is none. */
    public synchronized TableState table(int number) {
        if (number < 1 || number > states.size()) {
            throw new UnknownTable(number);
        }
        return states.get(number - 1);
    }

    /**
     * Seats the guests at the smallest free table with enough seats; of two such tables the one with the lower number.
     * Empty if no free table fits.
     */
    public synchronized Optional<Table> occupySmallestFree(String guest, int persons) {
        Optional<Table> chosen = states.stream()
            .filter(state -> !state.occupied() && state.table().seats() >= persons)
            .map(TableState::table)
            .min(Comparator.comparingInt(Table::seats).thenComparingInt(Table::number));
        chosen.ifPresentOrElse(
            table -> {
                states.set(table.number() - 1, new TableState(table, guest, persons));
                LOG.infof("TABLE_OCCUPIED table=%d guest=%s persons=%d", table.number(), guest, persons);
            },
            () -> LOG.infof("TABLE_NONE_FREE guest=%s persons=%d", guest, persons));
        return chosen;
    }

    /** Throws {@link UnknownTable} if there is no table with this number. */
    public boolean isOccupied(int number) {
        return table(number).occupied();
    }

    /**
     * The guests have left: the table is free again, and {@link TableFreed} is fired (outside the lock, so observers
     * may call back). Throws {@link UnknownTable} or {@link TableNotOccupied}.
     */
    public void free(int number) {
        synchronized (this) {
            TableState state = table(number);
            if (!state.occupied()) {
                throw new TableNotOccupied(number);
            }
            states.set(number - 1, new TableState(state.table(), null, 0));
        }
        LOG.infof("TABLE_FREED table=%d", number);
        tableFreed.fire(new TableFreed(number));
    }
}
