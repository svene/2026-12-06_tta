package org.acme.shop.feature.order;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.shop.cross.jdbc.Sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

@ApplicationScoped
class OrderService implements OrderSPI {

    @Inject
    Sql sql;

    @Override
    public PlacedOrder add(int table, Order order, OrderStatus status) {
        return sql.query("""
            insert into placed_order (table_number, item, quantity, status, placed_at)
            values (?, ?, ?, ?, now()) returning *""",
            OrderService::order, table, order.item(), order.quantity(), status.name()).getFirst();
    }

    @Override
    public List<PlacedOrder> all() {
        return sql.query("select * from placed_order order by id", OrderService::order);
    }

    @Override
    public int removeOf(int table) {
        return sql.update("delete from placed_order where table_number = ?", table);
    }

    private static PlacedOrder order(ResultSet r) throws SQLException {
        return new PlacedOrder(r.getLong("id"), r.getInt("table_number"), r.getString("item"), r.getInt("quantity"),
            OrderStatus.valueOf(r.getString("status")), Sql.instant(r, "placed_at"));
    }
}
