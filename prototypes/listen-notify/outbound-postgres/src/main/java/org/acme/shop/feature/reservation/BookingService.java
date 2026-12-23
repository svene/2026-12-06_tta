package org.acme.shop.feature.reservation;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.shop.cross.jdbc.Sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
class BookingService implements BookingSPI {

    @Inject
    Sql sql;

    @Override
    public Booking add(Reservation reservation) {
        return sql.query("""
            insert into booking (name, persons, status, requested_at) values (?, ?, 'PENDING', now()) returning *""",
            BookingService::booking, reservation.name(), reservation.persons()).getFirst();
    }

    @Override
    public List<Booking> all() {
        return sql.query("select * from booking order by id", BookingService::booking);
    }

    @Override
    public Optional<Booking> find(long id) {
        return sql.query("select * from booking where id = ?", BookingService::booking, id).stream().findFirst();
    }

    @Override
    public boolean replace(Booking b, BookingStatus expected) {
        return sql.update("""
            update booking set status = ?, table_number = ?, decided_at = ?, ended_at = ?
            where id = ? and status = ?""",
            b.status().name(), b.table(), b.decidedAt(), b.endedAt(), b.id(), expected.name()) == 1;
    }

    private static Booking booking(ResultSet r) throws SQLException {
        return new Booking(r.getLong("id"), r.getString("name"), r.getInt("persons"),
            BookingStatus.valueOf(r.getString("status")), r.getObject("table_number", Integer.class),
            Sql.instant(r, "requested_at"), Sql.instant(r, "decided_at"), Sql.instant(r, "ended_at"));
    }
}
