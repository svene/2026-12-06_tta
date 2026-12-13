package org.acme.shop.feature.frontenddemo;

import org.acme.shop.cross.htmlrender.app.UiRouteName;
import org.acme.shop.cross.htmlrender.infra.UiRouteSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.MultivaluedMap;

import java.util.Map;
import java.util.function.Function;

/** The Frontend demo slice's component routes: each builds the view model its template renders. Read only. */
@ApplicationScoped
public class FrontendDemoUiReceiver implements UiRouteSource {

	@Override
	public Map<UiRouteName, Function<MultivaluedMap<String, String>, Object>> routes() {
		return Map.of(
			UiRouteName.FrontendDemoPage, query -> new FrontendDemoPageVM(FrontendDemoFormVM.EMPTY),
			UiRouteName.FrontendDemoForm, query -> FrontendDemoFormVM.EMPTY,
			UiRouteName.FrontendDemoNotice, query -> FrontendDemoNoticeVM.SUBMITTED);
	}
}
