package org.acme.shop.cross.htmlrender.infra;

import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test of the route table: no Quarkus, no HTTP, and no app routes: the routes are this test's own {@link Route}s
 * and the sources are stubs. The app's real routes and sources are checked at boot (AppServerBootTest).
 */
class UiRouteReceiverUnitTest {

	private enum Route implements UiRoute { First, Second }

	private static final Set<Route> ALL = EnumSet.allOf(Route.class);

	@Test
	void answersTheEnvelope_withTheVmOfTheRoute_builtFromTheQuery() {
		var receiver = new UiRouteReceiver();
		receiver.buildTable(ALL, List.of(serving(ALL)));
		MultivaluedMap<String, String> query = new MultivaluedHashMap<>();
		query.putSingle("id", "42");

		assertThat(receiver.respond("Second", query)).isEqualTo(new UiResponse(Route.Second, "Second?id=42"));
	}

	@Test
	void unknownRoute_isNotFound() {
		var receiver = new UiRouteReceiver();
		receiver.buildTable(ALL, List.of(serving(ALL)));

		assertThatThrownBy(() -> receiver.respond("NoSuchRoute", new MultivaluedHashMap<>())).isInstanceOf(NotFoundException.class);
	}

	@Test
	void aRouteServedTwice_failsTheTable() {
		var all = serving(ALL);

		assertThatThrownBy(() -> new UiRouteReceiver().buildTable(ALL, List.of(all, all)))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("more than one UiRouteSource");
	}

	@Test
	void aRouteServedByNoSource_failsTheTable() {
		assertThatThrownBy(() -> new UiRouteReceiver().buildTable(ALL, List.of(serving(EnumSet.of(Route.Second)))))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("[First] not served by any UiRouteSource");
	}

	/** A source whose view model of each route is "<route>?id=<the id query parameter>". */
	private static UiRouteSource serving(Set<Route> routes) {
		Map<Route, Function<MultivaluedMap<String, String>, Object>> table = new EnumMap<>(Route.class);
		routes.forEach(route -> table.put(route, query -> route.name() + "?id=" + query.getFirst("id")));
		return () -> table;
	}
}
