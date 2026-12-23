package org.acme.shop.cross.table;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Table assignment, without Quarkus: the tables have 2, 2, 4, 4 and 6 seats. */
class TableHandlerTest {

    private final TableHandler tables = new TableHandler();

    @Test
    void occupySmallestFree_picksTheSmallestTableThatFits() {
        assertThat(tables.occupySmallestFree("Ada", 3)).contains(new Table(3, 4));
        assertThat(tables.occupySmallestFree("Bob", 1)).contains(new Table(1, 2));
        assertThat(tables.occupySmallestFree("Cy", 5)).contains(new Table(5, 6));
    }

    @Test
    void occupySmallestFree_takesTheLowerNumber_ofTwoEqualTables() {
        assertThat(tables.occupySmallestFree("Ada", 2)).contains(new Table(1, 2));
        assertThat(tables.occupySmallestFree("Bob", 2)).contains(new Table(2, 2));
    }

    @Test
    void occupySmallestFree_takesALargerTable_whenTheSmallOnesAreTaken() {
        tables.occupySmallestFree("Ada", 2);
        tables.occupySmallestFree("Bob", 2);
        assertThat(tables.occupySmallestFree("Cy", 2)).contains(new Table(3, 4));
    }

    @Test
    void occupySmallestFree_isEmpty_whenNoFreeTableFits() {
        assertThat(tables.occupySmallestFree("Ada", 7)).isEmpty();
        tables.occupySmallestFree("Bob", 6);
        assertThat(tables.occupySmallestFree("Cy", 5)).isEmpty();
    }

    @Test
    void tables_showWhoSitsWhere() {
        tables.occupySmallestFree("Ada", 3);
        assertThat(tables.tables()).hasSize(5);
        assertThat(tables.table(3)).isEqualTo(new TableState(new Table(3, 4), "Ada", 3));
        assertThat(tables.isOccupied(3)).isTrue();
        assertThat(tables.isOccupied(4)).isFalse();
    }

    @Test
    void anUnknownNumber_throwsUnknownTable() {
        assertThatThrownBy(() -> tables.isOccupied(0)).isInstanceOf(UnknownTable.class);
        assertThatThrownBy(() -> tables.table(6)).isInstanceOf(UnknownTable.class);
        assertThatThrownBy(() -> tables.free(6)).isInstanceOf(UnknownTable.class);
    }

    @Test
    void free_throws_forAFreeTable() {
        assertThatThrownBy(() -> tables.free(1)).isInstanceOf(TableNotOccupied.class);
    }
}
