package org.acme.shop.feature.order;

import org.acme.shop.cross.table.TableFreed;
import org.acme.shop.cross.table.TableHandler;
import org.acme.shop.cross.table.TableNotOccupied;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A sample use case: the guests at an occupied table order, and the order goes to the kitchen at once
 * ({@link OrderStatus#IN_KITCHEN}). When the guests leave, their table's orders go. Its public methods are its inbound
 * port. Replace it with your own feature slice.
 */
@ApplicationScoped
public class OrderHandler {

    private static final Logger LOG = Logger.getLogger(OrderHandler.class);

    /** Every order of an occupied table, oldest first. Stands in for an SPI that would store them. */
    private final List<PlacedOrder> orders = new ArrayList<>();

    private final AtomicLong ids = new AtomicLong();

    @Inject
    TableHandler tableHandler;

    /**
     * Takes an {@link Order}, never raw input. Throws {@code UnknownTable} for a table number that does not exist and
     * {@link TableNotOccupied} if nobody sits at the table.
     */
    public PlacedOrder place(int table, Order order) {
        PlacedOrder placed;
        synchronized (this) { // with the check inside, a table freed meanwhile cannot keep a stray order
            if (!tableHandler.isOccupied(table)) {
                throw new TableNotOccupied(table);
            }
            placed = new PlacedOrder(ids.incrementAndGet(), table, order.item(), order.quantity(),
                OrderStatus.IN_KITCHEN, Instant.now());
            orders.add(placed);
        }
        LOG.infof("ORDER_PLACED id=%d table=%d item=%s quantity=%d status=%s",
            placed.id(), table, order.item(), order.quantity(), placed.status());
        return placed;
    }

    /** The guests have left: their table's orders go. */
    void onTableFreed(@Observes TableFreed freed) {
        int removed;
        synchronized (this) {
            int before = orders.size();
            orders.removeIf(o -> o.table() == freed.number());
            removed = before - orders.size();
        }
        LOG.infof("ORDERS_REMOVED table=%d count=%d", freed.number(), removed);
    }

    /** Every order of an occupied table, oldest first. */
    public synchronized List<PlacedOrder> orders() {
        return List.copyOf(orders);
    }

    /** This table's orders, oldest first. */
    public synchronized List<PlacedOrder> orders(int table) {
        return orders.stream().filter(o -> o.table() == table).toList();
    }
}
