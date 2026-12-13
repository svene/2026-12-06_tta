package org.acme.shop.feature.reservation;

import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A sample use case, so the architecture rules have something to check from the start: a guest reserves a table
 * for a number of persons. Its public methods are its inbound port. Replace it with your own feature slice.
 */
@ApplicationScoped
public class ReservationHandler {

    private static final Logger LOG = Logger.getLogger(ReservationHandler.class);

    /** Stands in for an SPI: a real slice would hand the accepted reservation to an outbound port. */
    private final List<Reservation> accepted = new CopyOnWriteArrayList<>();

    /** Takes a {@link Reservation}, never raw input: the Receiver has turned the input into one, so no checks here. */
    public String accept(Reservation reservation) {
        LOG.infof("RESERVATION_PROCESSING name=%s persons=%d", reservation.name(), reservation.persons());
        accepted.add(reservation);
        return reservation.name() + ": " + reservation.persons() + " persons";
    }

    public List<Reservation> accepted() {
        return List.copyOf(accepted);
    }
}
