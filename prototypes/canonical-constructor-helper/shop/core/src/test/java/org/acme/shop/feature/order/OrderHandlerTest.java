package org.acme.shop.feature.order;

import org.acme.shop.cross.table.TableFreed;
import org.acme.shop.cross.table.TableHandler;
import org.acme.shop.cross.table.TableNotOccupied;
import org.acme.shop.cross.table.UnknownTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Placing orders and removing them when the guests leave, without Quarkus. */
class OrderHandlerTest {

    private final OrderHandler handler = new OrderHandler();
    private final TableHandler tables = new TableHandler();

    @BeforeEach
    void wire() {
        handler.tableHandler = tables;
        tables.occupySmallestFree("Ada", 2);
        tables.occupySmallestFree("Bob", 2);
    }

    @Test
    void place_storesTheOrderForItsTable() {
        PlacedOrder placed = handler.place(1, new Order("soup", 2));
        assertThat(placed.table()).isEqualTo(1);
        assertThat(placed.status()).isEqualTo(OrderStatus.IN_KITCHEN);
        assertThat(handler.orders(1)).containsExactly(placed);
        assertThat(handler.orders(2)).isEmpty();
    }

    @Test
    void place_throws_forAFreeOrUnknownTable() {
        assertThatThrownBy(() -> handler.place(3, new Order("soup", 1))).isInstanceOf(TableNotOccupied.class);
        assertThatThrownBy(() -> handler.place(9, new Order("soup", 1))).isInstanceOf(UnknownTable.class);
    }

    @Test
    void guestsLeaving_removeThatTablesOrders() {
        handler.place(1, new Order("soup", 2));
        PlacedOrder bobs = handler.place(2, new Order("bread", 1));
        handler.onTableFreed(new TableFreed(1));
        assertThat(handler.orders()).containsExactly(bobs);
    }
}
