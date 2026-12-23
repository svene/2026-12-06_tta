package org.acme.shop.cross.htmlrender.app;

/**
 * Every event an action receiver sends in {@code HX-Trigger} or the server pushes over {@code /ui-events} (or the
 * browser fires itself: {@code ChannelOpened}), and templates listen for in {@code hx-trigger}.
 * typescript-generator turns it into the {@code UiEventName} union, so templates name events through
 * {@code eventName(...)} from app/api.ts and a renamed event breaks {@code tsc --noEmit}.
 */
public enum UiEventName {
    /** A request was stored, still pending: in HX-Trigger for the acting page, and pushed for every other one. */
    ReservationAccepted,
    /** Pushed over server-sent events (see ReservationEventReceiver) once a request is decided, also when declined. */
    ReservationConfirmed,
    GuestsLeft,
    OrderPlaced,
    /** Fired by the browser (hx-ui-events) each time /ui-events opens, the first time included: components catch up. */
    ChannelOpened,
    /** Dev only, pushed over server-sent events with the build id in the data: the page reloads when the id changes. */
    DevReload,
}
