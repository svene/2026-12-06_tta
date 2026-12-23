package org.acme.shop.cross.htmlrender.infra;

import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * Answers every Page URL of the Page table with the {@link Shell}, whatever the request headers: the browser fills it.
 * {@code /} answers a redirect to the default page, the first of the table. There is no catch-all, so an unknown path
 * stays a 404.
 * <p>
 * One Vert.x route per page of the {@link UiPageCatalog}, so a new page needs its constant there and no Java here.
 */
@Singleton
public class PageReceiver {

    @Inject
    UiPageCatalog catalog;

    void register(@Observes Router router) {
        for (UiPageDefinition page : catalog.all()) {
            router.route(page.path()).method(HttpMethod.GET).method(HttpMethod.HEAD).handler(ctx -> ctx.response()
                .putHeader("Content-Type", "text/html; charset=utf-8")
                .putHeader("Cache-Control", Shell.CACHE_CONTROL)
                .end(Shell.html()));
        }
        // An empty table registers nothing here: PageTableCheck refuses it.
        catalog.all().stream().findFirst().ifPresent(defaultPage ->
            router.route("/").method(HttpMethod.GET).method(HttpMethod.HEAD).handler(ctx -> ctx.response()
                .setStatusCode(302)
                .putHeader("Location", defaultPage.path())
                .end()));
    }
}
