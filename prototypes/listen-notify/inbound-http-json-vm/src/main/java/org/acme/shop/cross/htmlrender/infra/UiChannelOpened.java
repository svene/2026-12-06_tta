package org.acme.shop.cross.htmlrender.infra;

/**
 * Fired (CDI) each time a page opens {@code /ui-events}, after the stream is registered. A bean that has something to
 * tell a page that just connected observes it and calls {@link UiEventsSSE#broadcast}; the dev reload does, to give a
 * page the current build id. Nobody observes it in production. A class, not a record: it is no Wire type.
 */
public final class UiChannelOpened {
}
