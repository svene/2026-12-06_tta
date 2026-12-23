package org.acme.shop.cross.htmlrender.infra;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks the Page table at boot, as {@link UiRouteReceiver} checks its route table: every route a page names is served
 * by a {@link UiRouteSource}, no two pages share a path, every path is a plain Page URL, and there is a page at all: the
 * first is the default page, which {@link PageReceiver} redirects {@code /} to. A broken table fails the boot (and
 * AppServerBootTest); the browser would otherwise find a 404 in place of a component.
 */
@Singleton
public class PageTableCheck {

    /** Quarkus's own paths (Component routes, push channel, assets, JSON API): a page there would hide them. */
    private static final List<String> RESERVED = List.of("/uiroute/", "/ui-events", "/js/", "/css/", "/api/");

    @Inject
    UiPageCatalog catalog;

    @Inject
    Instance<UiRouteSource> sources;

    void check(@Observes StartupEvent event) {
        check(catalog.all(), sources);
    }

    /** Separate from the startup observer, so a unit test can hand in its own pages and stub sources. */
    static void check(Collection<? extends UiPageDefinition> pages, Iterable<? extends UiRouteSource> sources) {
        Set<UiRoute> served = new HashSet<>();
        sources.forEach(source -> served.addAll(source.routes().keySet()));
        Map<String, String> pageOfPath = new HashMap<>();
        List<String> problems = new ArrayList<>();
        if (pages.isEmpty()) {
            problems.add("no page; the first is the default page, which / redirects to");
        }
        for (UiPageDefinition page : pages) {
            String path = page.path();
            if (path == null || !path.startsWith("/") || path.contains("?") || path.contains("#")
                || RESERVED.stream().anyMatch(path::startsWith)) {
                problems.add("page " + page.name() + " has path " + path + ", not a plain path outside " + RESERVED);
            }
            String other = pageOfPath.putIfAbsent(path, page.name());
            if (other != null) {
                problems.add("pages " + other + " and " + page.name() + " share the path " + path);
            }
            if (page.routes().isEmpty()) {
                problems.add("page " + page.name() + " names no route");
            }
            for (PageRoute route : page.routes()) {
                if (!served.contains(route.route())) {
                    problems.add("page " + page.name() + " names route " + route.route().name() + ", served by no UiRouteSource");
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Page table: " + String.join("; ", problems));
        }
    }
}
