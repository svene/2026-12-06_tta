package org.acme.shop.feature.reservation;

import org.acme.shop.cross.table.Table;
import org.acme.shop.cross.table.TableHandler;
import org.acme.shop.cross.table.TableNotOccupied;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A sample use case: a guest asks for a table for a number of persons. {@link #request} answers at once with a
 * pending {@link Booking}; after {@code restaurant.confirm-delay} the restaurant decides it, once: it seats the
 * guests at the smallest free table that fits, or declines. {@link #leave} ends a booking when the guests go. Its
 * public methods are its inbound port. Replace it with your own feature slice.
 */
@ApplicationScoped
public class ReservationHandler {

    private static final Logger LOG = Logger.getLogger(ReservationHandler.class);

    @Inject
    BookingSPI bookings;

    @Inject
    TableHandler tableHandler;

    @Inject
    Event<ReservationConfirmed> reservationConfirmed;

    /** How long a request waits before it is decided, so the guest sees "waiting" first. */
    @ConfigProperty(name = "restaurant.confirm-delay", defaultValue = "3s")
    Duration confirmDelay;

    /**
     * Takes a {@link Reservation}, never raw input: the Receiver has turned the input into one, so no checks here.
     * Stores it as {@link BookingStatus#PENDING} and returns at once; a virtual thread decides it after the delay.
     */
    public Booking request(Reservation reservation) {
        Booking booking = bookings.add(reservation);
        LOG.infof("RESERVATION_REQUESTED id=%d name=%s persons=%d", booking.id(), booking.name(), booking.persons());
        Thread.ofVirtual().name("decide-reservation-" + booking.id()).start(() -> {
            try {
                Thread.sleep(confirmDelay);
                decide(booking.id());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        return booking;
    }

    /**
     * Decides a pending booking: {@link BookingStatus#CONFIRMED} at the smallest free table that fits, else
     * {@link BookingStatus#DECLINED}. Either way {@link ReservationConfirmed} is fired, after the decision is stored. A booking is decided once; deciding it again returns it unchanged
     * and fires nothing.
     */
    public Booking decide(long id) {
        Booking booking = booking(id).orElseThrow(() -> new IllegalArgumentException("no booking " + id));
        if (booking.status() != BookingStatus.PENDING) {
            LOG.infof("RESERVATION_ALREADY_DECIDED id=%d status=%s", id, booking.status());
            return booking;
        }
        Optional<Table> table = tableHandler.occupySmallestFree(booking.name(), booking.persons());
        Booking decided = new Booking(id, booking.name(), booking.persons(),
            table.isPresent() ? BookingStatus.CONFIRMED : BookingStatus.DECLINED,
            table.map(Table::number).orElse(null), booking.requestedAt(), Instant.now(), null);
        bookings.replace(decided, BookingStatus.PENDING);
        LOG.infof("RESERVATION_%s id=%d table=%s", decided.status(), id, decided.table());
        reservationConfirmed.fire(new ReservationConfirmed(id));
        return decided;
    }

    /**
     * The guests at this table leave: their booking becomes {@link BookingStatus#ENDED} and the table is freed.
     * Throws {@code UnknownTable} for a table number that does not exist and {@link TableNotOccupied} if no confirmed
     * booking sits there.
     */
    public Booking leave(int table) {
        tableHandler.table(table);
        Booking booking = bookings.all().stream()
            .filter(b -> b.status() == BookingStatus.CONFIRMED && Integer.valueOf(table).equals(b.table()))
            .findFirst()
            .orElseThrow(() -> new TableNotOccupied(table));
        Booking ended = new Booking(booking.id(), booking.name(), booking.persons(), BookingStatus.ENDED, booking.table(),
            booking.requestedAt(), booking.decidedAt(), Instant.now());
        if (!bookings.replace(ended, BookingStatus.CONFIRMED)) {
            throw new TableNotOccupied(table);
        }
        LOG.infof("RESERVATION_ENDED id=%d table=%d", ended.id(), table);
        tableHandler.free(table);
        return ended;
    }

    /** Every booking, oldest first. */
    public List<Booking> bookings() {
        return bookings.all();
    }

    public Optional<Booking> booking(long id) {
        return bookings.find(id);
    }
}
