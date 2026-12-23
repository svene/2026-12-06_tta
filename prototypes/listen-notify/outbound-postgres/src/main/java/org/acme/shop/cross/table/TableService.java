package org.acme.shop.cross.table;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.shop.cross.jdbc.Sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
class TableService implements TableSPI {

    @Inject
    Sql sql;

    @Override
    public List<TableState> all() {
        return sql.query("select * from shop_table order by number", TableService::state);
    }

    @Override
    public Optional<TableState> find(int number) {
        return sql.query("select * from shop_table where number = ?", TableService::state, number).stream().findFirst();
    }

    @Override
    public Optional<Table> occupySmallestFree(String guest, int persons) {
        return sql.query("""
            update shop_table set guest = ?, persons = ? where number = (
                select number from shop_table where guest is null and seats >= ?
                order by seats, number limit 1 for update skip locked)
            returning *""", TableService::state, guest, persons, persons).stream().findFirst().map(TableState::table);
    }

    @Override
    public boolean free(int number) {
        return sql.update("update shop_table set guest = null, persons = 0 where number = ? and guest is not null", number) == 1;
    }

    private static TableState state(ResultSet r) throws SQLException {
        return new TableState(new Table(r.getInt("number"), r.getInt("seats")), r.getString("guest"), r.getInt("persons"));
    }
}
