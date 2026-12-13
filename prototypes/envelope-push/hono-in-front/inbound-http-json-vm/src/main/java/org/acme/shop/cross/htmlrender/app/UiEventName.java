package org.acme.shop.cross.htmlrender.app;

/**
 * Every event an action receiver sends in {@code HX-Trigger}, and templates listen for in {@code hx-trigger}.
 * typescript-generator turns it into the {@code UiEventName} union, so templates name events through
 * {@code eventName(...)} from app/api.ts and a renamed event breaks {@code tsc --noEmit}.
 */
public enum UiEventName {
    ReservationAccepted,
    FrontendDemoSubmitted,
}
