package org.acme.shop.feature.reservation;

import org.acme.shop.cross.event.RecordingEvent;
import org.acme.shop.cross.table.TableFreed;
import org.acme.shop.cross.table.TableHandler;
import org.acme.shop.cross.table.TableNotOccupied;
import org.acme.shop.cross.table.TestTables;
import org.acme.shop.cross.table.UnknownTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Deciding and ending bookings, without Quarkus: the delay is so long the background decision never comes, and the
 * tests call {@link ReservationHandler#decide} themselves, so they are fast and deterministic.
 */
class ReservationHandlerTest {

    private final ReservationHandler handler = new ReservationHandler();
    private final List<TableFreed> freed = new ArrayList<>();
    private final TableHandler tables = TestTables.recordingFreed(freed);
    private final List<ReservationConfirmed> fired = new ArrayList<>();

    @BeforeEach
    void wire() {
        handler.tableHandler = tables;
        handler.reservationConfirmed = new RecordingEvent<>(fired);
        handler.confirmDelay = Duration.ofHours(1);
    }

    @Test
    void request_isPending_untilDecided() {
        Booking booking = handler.request(new Reservation("Ada", 3));
        assertThat(booking.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(booking.table()).isNull();
        assertThat(handler.booking(booking.id())).contains(booking);
    }

    @Test
    void decide_confirmsAtTheSmallestFreeTableThatFits() {
        Booking decided = handler.decide(handler.request(new Reservation("Ada", 3)).id());
        assertThat(decided.status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(decided.table()).isEqualTo(3);
        assertThat(decided.decidedAt()).isNotNull();
        assertThat(tables.isOccupied(3)).isTrue();
    }

    @Test
    void decide_firesTheId_onConfirmAndOnDecline() {
        long confirmed = handler.request(new Reservation("Ada", 6)).id();
        long declined = handler.request(new Reservation("Bob", 5)).id();
        assertThat(fired).isEmpty();
        assertThat(handler.decide(confirmed).status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(handler.decide(declined).status()).isEqualTo(BookingStatus.DECLINED);
        assertThat(fired).containsExactly(new ReservationConfirmed(confirmed), new ReservationConfirmed(declined));
    }

    @Test
    void decide_declines_whenNoFreeTableFits() {
        handler.decide(handler.request(new Reservation("Ada", 6)).id());
        Booking declined = handler.decide(handler.request(new Reservation("Bob", 5)).id());
        assertThat(declined.status()).isEqualTo(BookingStatus.DECLINED);
        assertThat(declined.table()).isNull();
    }

    @Test
    void decide_decidesOnce() {
        long id = handler.request(new Reservation("Ada", 2)).id();
        Booking first = handler.decide(id);
        assertThat(handler.decide(id)).isEqualTo(first);
        assertThat(tables.tables()).filteredOn(state -> state.occupied()).hasSize(1);
        assertThat(fired).containsExactly(new ReservationConfirmed(id));
    }

    @Test
    void leave_endsTheBookingAndFreesTheTable() {
        Booking confirmed = handler.decide(handler.request(new Reservation("Ada", 2)).id());
        Booking ended = handler.leave(confirmed.table());
        assertThat(ended.status()).isEqualTo(BookingStatus.ENDED);
        assertThat(ended.endedAt()).isNotNull();
        assertThat(tables.isOccupied(confirmed.table())).isFalse();
        assertThat(freed).containsExactly(new TableFreed(confirmed.table()));
    }

    @Test
    void leave_throws_forAFreeOrUnknownTable() {
        assertThatThrownBy(() -> handler.leave(1)).isInstanceOf(TableNotOccupied.class);
        assertThatThrownBy(() -> handler.leave(9)).isInstanceOf(UnknownTable.class);
    }

    @Test
    void bookings_areTheHistory_oldestFirst() {
        long ada = handler.request(new Reservation("Ada", 2)).id();
        long bob = handler.request(new Reservation("Bob", 7)).id();
        handler.decide(bob);
        handler.leave(handler.decide(ada).table());
        assertThat(handler.bookings()).extracting(Booking::name, Booking::status)
            .containsExactly(tuple("Ada", BookingStatus.ENDED),
                tuple("Bob", BookingStatus.DECLINED));
    }
}
