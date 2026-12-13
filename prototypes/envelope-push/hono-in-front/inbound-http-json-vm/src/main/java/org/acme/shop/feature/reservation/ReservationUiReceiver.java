package org.acme.shop.feature.reservation;

import org.acme.shop.cross.htmlrender.app.UiRouteName;
import org.acme.shop.cross.htmlrender.infra.UiRouteSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MultivaluedMap;

import java.util.Map;
import java.util.function.Function;

/** The reservation slice's component routes: each builds the view model its template renders. Read only. */
@ApplicationScoped
public class ReservationUiReceiver implements UiRouteSource {

	@Inject
	ReservationHandler reservationHandler;

	@Override
	public Map<UiRouteName, Function<MultivaluedMap<String, String>, Object>> routes() {
		return Map.of(
			UiRouteName.ReservationPage, query -> new ReservationPageVM(list(), ReservationFormVM.EMPTY),
			UiRouteName.ReservationList, query -> list(),
			UiRouteName.ReservationForm, query -> ReservationFormVM.EMPTY);
	}

	private ReservationListVM list() {
		return ReservationListVM.of(reservationHandler.accepted());
	}
}
