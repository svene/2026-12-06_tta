package org.acme.shop.cross.htmlrender.infra;

import io.quarkus.runtime.StartupEvent;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The one GET endpoint for components: {@code /uiroute/{name}} answers {@code {route, vm}} for every route of the
 * {@link UiRouteCatalog}, the view model built by the feature's {@link UiRouteSource}. Mutations live in the features'
 * {@code *ActionReceiver} classes, a separate concept.
 * <p>
 * The table is built at startup; a route served twice or not at all fails the boot (and AppServerBootTest).
 */
@RunOnVirtualThread
@Path("/uiroute")
public class UiRouteReceiver {

    @Inject
    UiRouteCatalog catalog;

    @Inject
    Instance<UiRouteSource> sources;

    private final Map<String, UiRoute> byName = new HashMap<>();
    private final Map<UiRoute, Function<MultivaluedMap<String, String>, Object>> table = new HashMap<>();

    void buildTable(@Observes StartupEvent event) {
        buildTable(catalog.all(), sources);
    }

    /** Separate from the startup observer, so a unit test can hand in its own routes and stub sources. */
    void buildTable(Collection<? extends UiRoute> routes, Iterable<? extends UiRouteSource> sources) {
        byName.clear();
        table.clear();
        for (UiRouteSource source : sources) {
            source.routes().forEach((route, vm) -> {
                if (table.putIfAbsent(route, vm) != null) {
                    throw new IllegalStateException("Route " + route.name() + " is served by more than one UiRouteSource");
                }
            });
        }
        Map<String, UiRoute> missing = new LinkedHashMap<>();
        for (UiRoute route : routes) {
            byName.put(route.name(), route);
            if (!table.containsKey(route)) missing.put(route.name(), route);
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Routes " + List.copyOf(missing.keySet()) + " not served by any UiRouteSource");
        }
    }

    @GET
    @Path("/{name}")
    @Produces(MediaType.APPLICATION_JSON)
    public UiResponse uiroute(@PathParam("name") String name, @Context UriInfo uriInfo) {
        return respond(name, uriInfo.getQueryParameters());
    }

    UiResponse respond(String name, MultivaluedMap<String, String> query) {
        UiRoute route = byName.get(name);
        if (route == null) {
            throw new NotFoundException("Unknown uiroute: " + name);
        }
        return new UiResponse(route, table.get(route).apply(query));
    }
}
