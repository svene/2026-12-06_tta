package org.acme.shop.cross.htmlrender.infra;

import io.vertx.ext.web.Router;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

/**
 * Lets the browser keep the bundle and the Message catalogs for good. Their names hold a hash of their content
 * ({@code hx-hono-<hash>.js}, {@code /i18n/<tag>-<hash>.json}, see {@code bundle.mjs}), so a changed one has another URL:
 * the shell names the bundle ({@link Shell#CACHE_CONTROL}), the bundle its catalogs.
 * <p>
 * Only an answer that has the file: a cached 404 would outlive its cause. Quarkus serves the file itself.
 */
@Singleton
public class BundleCaching {

    private static final String HASHED = "/js/hono/hx-hono-[A-Z0-9]+\\.js(\\.map)?|/i18n/[A-Za-z-]+-[A-Z0-9]+\\.json";
    private static final String ONE_YEAR = "public, immutable, max-age=31536000";

    void register(@Observes Router router) {
        router.routeWithRegex(HASHED).handler(ctx -> {
            ctx.addHeadersEndHandler(sent -> {
                int status = ctx.response().getStatusCode();
                if (status == 200 || status == 206 || status == 304) {
                    ctx.response().putHeader("Cache-Control", ONE_YEAR);
                }
            });
            ctx.next();
        });
    }
}
