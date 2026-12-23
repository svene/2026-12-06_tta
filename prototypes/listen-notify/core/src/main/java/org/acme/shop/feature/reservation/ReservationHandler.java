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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A sample use case: a guest asks for a table for a number of persons. {@link #request} answers at once with a
 * pending {@link Booking}; after {@code restaurant.confirm-delay} the restaurant decides it, once: it seats the
 * guests at the smallest free table that fits, or declines. {@link #leave} ends a booking when the guests go. Its
 * public methods are its inbound port. Replace it with your own feature slice.
 */
@ApplicationScoped
public class ReservationHandler {

    private static final Logger LOG = Logger.getLogger(ReservationHandler.class);

    /** Every booking, oldest first. Stands in for an SPI: a real slice would store them through an outbound port. */
    private final List<Booking> bookings = new ArrayList<>();

    private final AtomicLong ids = new AtomicLong();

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
        Booking booking = new Booking(ids.incrementAndGet(), reservation.name(), reservation.persons(),
            BookingStatus.PENDING, null, Instant.now(), null, null);
        synchronized (this) {
            bookings.add(booking);
        }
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
     * {@link BookingStatus#DECLINED}. Either way {@link ReservationConfirmed} is fired, after the decision is stored and
     * outside the lock, so observers may call back. A booking is decided once; deciding it again returns it unchanged
     * and fires nothing.
     */
    public Booking decide(long id) {
        Booking decided;
        synchronized (this) {
            Booking booking = find(id).orElseThrow(() -> new IllegalArgumentException("no booking " + id));
            if (booking.status() != BookingStatus.PENDING) {
                LOG.infof("RESERVATION_ALREADY_DECIDED id=%d status=%s", id, booking.status());
                return booking;
            }
            Optional<Table> table = tableHandler.occupySmallestFree(booking.name(), booking.persons());
            decided = table
                .map(t -> new Booking(id, booking.name(), booking.persons(), BookingStatus.CONFIRMED, t.number(),
                    booking.requestedAt(), Instant.now(), null))
                .orElseGet(() -> new Booking(id, booking.name(), booking.persons(), BookingStatus.DECLINED, null,
                    booking.requestedAt(), Instant.now(), null));
            replace(decided);
        }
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
        Booking ended;
        synchronized (this) {
            Booking booking = bookings.stream()
                .filter(b -> b.status() == BookingStatus.CONFIRMED && Integer.valueOf(table).equals(b.table()))
                .findFirst()
                .orElseThrow(() -> new TableNotOccupied(table));
            ended = new Booking(booking.id(), booking.name(), booking.persons(), BookingStatus.ENDED, booking.table(),
                booking.requestedAt(), booking.decidedAt(), Instant.now());
            replace(ended);
        }
        LOG.infof("RESERVATION_ENDED id=%d table=%d", ended.id(), table);
        tableHandler.free(table);
        return ended;
    }

    /** Every booking, oldest first. */
    public synchronized List<Booking> bookings() {
        return List.copyOf(bookings);
    }

    public synchronized Optional<Booking> booking(long id) {
        return find(id);
    }

    private Optional<Booking> find(long id) {
        return bookings.stream().filter(b -> b.id() == id).findFirst();
    }

    private void replace(Booking booking) {
        bookings.replaceAll(b -> b.id() == booking.id() ? booking : b);
    }
}
