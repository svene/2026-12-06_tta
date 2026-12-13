package org.acme.shop.cross.htmlrender.infra;

/**
 * A component route, as infra sees it: only its name, which is the {@code /uiroute/{name}} segment and the
 * {@code route} of the envelope. Implemented by the app's route name enum, so infra never names it.
 */
public interface UiRoute {

    String name();
}
