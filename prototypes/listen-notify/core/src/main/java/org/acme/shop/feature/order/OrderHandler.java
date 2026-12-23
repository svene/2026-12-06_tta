package org.acme.shop.feature.order;

import org.acme.shop.cross.table.TableFreed;
import org.acme.shop.cross.table.TableHandler;
import org.acme.shop.cross.table.TableNotOccupied;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.List;

/**
 * The guests at an occupied table order, and the order goes to the kitchen at once. When the guests leave, their
 * table's orders go. Stored through {@link OrderSPI}, so every replica sees the same orders.
 */
@ApplicationScoped
public class OrderHandler {

    private static final Logger LOG = Logger.getLogger(OrderHandler.class);

    @Inject
    OrderSPI orders;

    @Inject
    TableHandler tableHandler;

    /** Throws {@code UnknownTable} or {@link TableNotOccupied}. */
    public PlacedOrder place(int table, Order order) {
        if (!tableHandler.isOccupied(table)) {
            throw new TableNotOccupied(table);
        }
        PlacedOrder placed = orders.add(table, order, OrderStatus.IN_KITCHEN);
        LOG.infof("ORDER_PLACED id=%d table=%d item=%s quantity=%d status=%s",
            placed.id(), table, order.item(), order.quantity(), placed.status());
        return placed;
    }

    void onTableFreed(@Observes TableFreed freed) {
        LOG.infof("ORDERS_REMOVED table=%d count=%d", freed.number(), orders.removeOf(freed.number()));
    }

    /** Every order of an occupied table, oldest first. */
    public List<PlacedOrder> orders() {
        return orders.all();
    }

    /** This table's orders, oldest first. */
    public List<PlacedOrder> orders(int table) {
        return orders.all().stream().filter(o -> o.table() == table).toList();
    }
}
