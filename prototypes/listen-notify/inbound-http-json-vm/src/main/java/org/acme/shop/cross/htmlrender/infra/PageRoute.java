package org.acme.shop.cross.htmlrender.infra;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * One component route of a page, with the query the browser sends to {@code /uiroute/{name}}, e.g. {@code id=42};
 * {@code null} for none.
 */
@RegisterForReflection
public record PageRoute(UiRoute route, String query) {

    public static PageRoute of(UiRoute route) {
        return new PageRoute(route, null);
    }

    public static PageRoute of(UiRoute route, String query) {
        return new PageRoute(route, query);
    }
}
