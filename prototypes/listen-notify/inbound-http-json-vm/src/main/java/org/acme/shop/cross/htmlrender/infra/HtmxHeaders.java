package org.acme.shop.cross.htmlrender.infra;

/** The htmx response headers an action receiver sets. */
public final class HtmxHeaders {

    /** Fires the named event (the app's {@code UiEventName}) on the requesting element; it bubbles to {@code body}. */
    public static final String HX_TRIGGER = "HX-Trigger";

    /** Makes the browser navigate to the given Page URL, never to a Component route. */
    public static final String HX_REDIRECT = "HX-Redirect";

    private HtmxHeaders() {
    }
}
