package org.acme.shop.cross.table;

import java.util.List;
import java.util.Optional;

/** Outbound port: the tables, shared by all replicas. Every method commits before it returns. */
public interface TableSPI {

    List<TableState> all();

    Optional<TableState> find(int number);

    /** Atomic across replicas. */
    Optional<Table> occupySmallestFree(String guest, int persons);

    /** False if nobody sat there. */
    boolean free(int number);
}
