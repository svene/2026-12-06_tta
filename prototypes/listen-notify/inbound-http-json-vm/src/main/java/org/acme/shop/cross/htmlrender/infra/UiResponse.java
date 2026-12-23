package org.acme.shop.cross.htmlrender.infra;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * The JSON envelope every {@code /uiroute/*} endpoint returns:
 * {@code {"route":"RestaurantPage","vm":{…}}}.
 * <p>
 * The route name travels with the data, so the browser-side {@code hono} htmx extension (infra/hx-hono.ts) knows which
 * template to run on {@code vm} without an extra header or per-element attribute. No HTML is rendered on the server.
 */
@RegisterForReflection
public record UiResponse(UiRoute route, Object vm) {
}
