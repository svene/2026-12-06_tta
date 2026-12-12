package org.acme.hh.cross.htmlrender.infra;

import io.quarkus.vertx.web.Route;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * PROTOTYPE #19: Quarkus answers each Page URL with the one static shell; "/" is a 302 to the Default page. Every
 * request is logged with its htmx headers, to observe boosted navigation and history restore.
 */
@ApplicationScoped
public class PageShellRoutes {

    private static final String SHELL = load();

    private static String load() {
        try (InputStream in = PageShellRoutes.class.getResourceAsStream("/shell/index.html")) {
            String boost = switch (System.getProperty("proto.boost", "plain")) {
                case "inherited" -> "hx-boost:inherited=\"true\"";
                case "none" -> "";
                default -> "hx-boost=\"true\"";
            };
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("NAV_BOOST", boost);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Route(path = "/*", order = 1, type = Route.HandlerType.NORMAL)
    void log(RoutingContext rc) {
        var h = rc.request().headers();
        System.out.printf("REQ %s %s HX-Request=%s HX-Boosted=%s HX-Request-Type=%s HX-History-Restore-Request=%s HX-Target=%s%n",
                rc.request().method(), rc.request().uri(), h.get("HX-Request"), h.get("HX-Boosted"),
                h.get("HX-Request-Type"), h.get("HX-History-Restore-Request"), h.get("HX-Target"));
        rc.next();
    }

    @Route(path = "/", methods = Route.HttpMethod.GET)
    void root(RoutingContext rc) {
        rc.response().setStatusCode(302).putHeader("Location", "/restaurant").end();
    }

    @Route(path = "/restaurant", methods = Route.HttpMethod.GET)
    void restaurant(RoutingContext rc) {
        shell(rc);
    }

    @Route(path = "/frontend-demo", methods = Route.HttpMethod.GET)
    void frontendDemo(RoutingContext rc) {
        shell(rc);
    }

    private void shell(RoutingContext rc) {
        rc.response().putHeader("Content-Type", "text/html; charset=utf-8").end(SHELL);
    }
}
