package org.acme.shop.proto;

import io.quarkus.vertx.web.RouteFilter;
import io.vertx.ext.web.RoutingContext;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * PROTOTYPE (throwaway, #29), variant B: a request from htmx (HX-Request: true, which hx-sse's
 * connect and reconnect fetches carry too) gets 401 + HX-Refresh: true instead of
 * form auth's 302 to the login page. A browser navigation still gets the 302.
 * Off unless -Dproto.htmx401=true.
 */
public class LoginChallengeFilter {

    @ConfigProperty(name = "proto.htmx401", defaultValue = "false")
    boolean on;

    @RouteFilter(1000)
    void challenge(RoutingContext rc) {
        if (on && "true".equals(rc.request().getHeader("HX-Request"))) {
            rc.addHeadersEndHandler(v -> {
                var res = rc.response();
                String loc = res.headers().get("Location");
                if (res.getStatusCode() == 302 && loc != null && loc.contains("/login.html")) {
                    res.setStatusCode(401);
                    res.headers().remove("Location");
                    res.putHeader("HX-Refresh", "true"); // reload the page: its own 302 to login remembers the page, not the fragment
                }
            });
        }
        rc.next();
    }
}
