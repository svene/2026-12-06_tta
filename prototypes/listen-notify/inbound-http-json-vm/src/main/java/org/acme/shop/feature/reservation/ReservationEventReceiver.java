package org.acme.shop.feature.reservation;

import org.acme.shop.cross.htmlrender.app.UiEventName;
import org.acme.shop.cross.htmlrender.infra.UiEventsSSE;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

/**
 * Receives ReservationHandler's ReservationConfirmed event (the restaurant confirmed or declined a request) and tells
 * every open browser over server-sent events, so the waiting row with this id re-fetches itself at once.
 */
@ApplicationScoped
public class ReservationEventReceiver {

	private static final Logger LOG = Logger.getLogger(ReservationEventReceiver.class);

	@Inject
	UiEventsSSE uiEventsSSE;

	void on(@Observes ReservationConfirmed event) {
		LOG.infof("RESERVATION_CONFIRMED_EVENT id=%d", event.id());
		uiEventsSSE.broadcast(UiEventName.ReservationConfirmed.name(), String.valueOf(event.id()));
	}
}
