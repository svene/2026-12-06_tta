package org.acme.shop.cross.htmlrender.app;

import org.acme.shop.cross.htmlrender.infra.PageRoute;
import org.acme.shop.cross.htmlrender.infra.PageTableCheck;
import org.acme.shop.cross.htmlrender.infra.PageTableWriter;
import org.acme.shop.cross.htmlrender.infra.UiPageCatalog;
import org.acme.shop.cross.htmlrender.infra.UiPageDefinition;
import jakarta.inject.Singleton;

import java.util.List;

/**
 * The Page table: every Page URL the Front server (ui-hono) answers, with the page's title and the component routes,
 * with their queries, whose envelopes make up the page, in order. A Page URL is a plain path, never {@code /uiroute/...};
 * it may share its path with an Action ({@code GET} page, {@code POST} Action).
 * <p>
 * The first constant is the default page: the Front server answers {@code /} with a redirect to it. The constants are
 * also the Front server's menu, in this order.
 * <p>
 * The source of truth for both sides, as {@link UiRouteName} is: typescript-generator turns the constants into the
 * {@code UiPage} union, {@link PageTableWriter} writes the table into {@code generated/types/ui-pages.ts}, and ui-hono's
 * {@code src/pages.ts} declares {@code satisfies Record<UiPage, PageEntry>}, so a page naming an unknown route breaks
 * {@code tsc --noEmit}; {@link PageTableCheck} fails the boot when a page names a route no source serves, or two pages
 * share a path.
 */
public enum UiPage implements UiPageDefinition {
    Restaurant("/restaurant", "Restaurant",
        PageRoute.of(UiRouteName.ReservationPage)),
    FrontendDemo("/frontend-demo", "Frontend demo", PageRoute.of(UiRouteName.FrontendDemoPage)),
    ;

    private final String path;
    private final String title;
    private final List<PageRoute> routes;

    UiPage(String path, String title, PageRoute... routes) {
        this.path = path;
        this.title = title;
        this.routes = List.of(routes);
    }

    @Override
    public String path() {
        return path;
    }

    @Override
    public String title() {
        return title;
    }

    @Override
    public List<PageRoute> routes() {
        return routes;
    }

    /** Hands every value to the infra side ({@link PageTableCheck}), which cannot name this enum. */
    @Singleton
    static class Catalog implements UiPageCatalog {

        @Override
        public List<UiPage> all() {
            return List.of(values());
        }
    }
}
