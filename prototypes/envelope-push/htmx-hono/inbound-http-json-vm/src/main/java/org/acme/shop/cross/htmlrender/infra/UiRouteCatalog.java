package org.acme.shop.cross.htmlrender.infra;

import java.util.Collection;

/**
 * Every component route of the app: one bean, provided by the app next to its route name enum. {@link UiRouteReceiver}
 * looks names up in it and fails the boot when one of them has no {@link UiRouteSource}.
 */
public interface UiRouteCatalog {

    Collection<? extends UiRoute> all();
}
