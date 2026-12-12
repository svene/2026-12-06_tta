package org.acme.shop.cross.htmlrender.app;

/**
 * The events the action receivers send in {@code HX-Trigger}, as Java constants. The spec's {@code HX-Trigger} enums
 * (inbound-http-json-vm.yaml) are the source of truth: templates name events through {@code eventName(...)} from
 * infra/spec.ts, the contract tests check every header an action receiver sends against the enum, and
 * WireTypeStructureTest checks these constants against the enums.
 */
public enum UiEventName {
    ReservationAccepted,
    FrontendDemoSubmitted,
}
