package org.acme.shop.cross.htmlrender.infra;

import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test of the Page table's boot check and its TypeScript: no Quarkus and no app pages; the pages and routes are
 * this test's own, the sources are stubs. The app's real Page table is checked at boot (AppServerBootTest) and by
 * {@code tsc --noEmit} in ui-hono.
 */
class PageTableUnitTest {

	private enum Route implements UiRoute { First, Second }

	private record Page(String name, String path, String title, List<PageRoute> routes) implements UiPageDefinition {
		static Page of(String name, String path, Route... routes) {
			return new Page(name, path, name, java.util.Arrays.stream(routes).map(PageRoute::of).toList());
		}
	}

	@Test
	void aTableWhoseRoutesAreServed_passes() {
		assertThatCode(() -> PageTableCheck.check(
			List.of(Page.of("One", "/one", Route.First), Page.of("Two", "/one/two", Route.First, Route.Second)),
			List.of(serving(EnumSet.allOf(Route.class)))))
			.doesNotThrowAnyException();
	}

	@Test
	void aPageNamingARouteNoSourceServes_failsTheBoot() {
		assertThatThrownBy(() -> PageTableCheck.check(
			List.of(Page.of("One", "/one", Route.First, Route.Second)),
			List.of(serving(Set.of(Route.First)))))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("page One names route Second, served by no UiRouteSource");
	}

	@Test
	void twoPagesSharingAPath_failTheBoot() {
		assertThatThrownBy(() -> PageTableCheck.check(
			List.of(Page.of("One", "/same", Route.First), Page.of("Two", "/same", Route.Second)),
			List.of(serving(EnumSet.allOf(Route.class)))))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("pages One and Two share the path /same");
	}

	@Test
	void aPathThatIsNoPlainPageUrl_failsTheBoot() {
		assertThatThrownBy(() -> PageTableCheck.check(
			List.of(Page.of("One", "/uiroute/First", Route.First), Page.of("Two", "two", Route.First),
				Page.of("Three", "/three", new Route[0])),
			List.of(serving(EnumSet.allOf(Route.class)))))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("page One has path /uiroute/First")
			.hasMessageContaining("page Two has path two")
			.hasMessageContaining("page Three names no route");
	}

	@Test
	void anEmptyTable_failsTheBoot_forItHasNoDefaultPage() {
		assertThatThrownBy(() -> PageTableCheck.check(List.of(), List.of(serving(EnumSet.allOf(Route.class)))))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("no page; the first is the default page");
	}

	@Test
	void theTypeScriptTable_isKeyedByPage_withRoutesAndQueries() {
		var pages = List.of(
			Page.of("One", "/one", Route.First),
			new Page("Two", "/two", "Say \"two\"", List.of(PageRoute.of(Route.Second, "id=42"))));

		assertThat(PageTableWriter.typeScript(pages, "Test")).isEqualTo("""
			// Generated from Test by %s: do not edit.
			export const uiPages = {
				One: {path: "/one", title: "One", routes: [{name: "First"}]},
				Two: {path: "/two", title: "Say \\"two\\"", routes: [{name: "Second", query: "id=42"}]},
			} as const;
			""".formatted(PageTableWriter.class.getName()));
	}

	private static UiRouteSource serving(Set<Route> routes) {
		Map<Route, Function<MultivaluedMap<String, String>, Object>> table = new LinkedHashMap<>();
		routes.forEach(route -> table.put(route, query -> route.name()));
		return () -> table;
	}
}
