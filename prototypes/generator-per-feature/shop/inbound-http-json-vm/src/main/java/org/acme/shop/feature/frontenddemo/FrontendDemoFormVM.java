package org.acme.shop.feature.frontenddemo;

import org.acme.shop.cross.htmlrender.infra.FieldConstraints;

import java.util.Map;

/**
 * View model of the FrontendDemoForm route: the Field constraints, input attributes per field name, which the
 * template spreads onto each input with {@code attrs(...)} so the browser blocks what it can before a request is
 * sent. The rule across fields ("to after from") and the Business rule are not among them: only the server checks
 * those. They are read from the constraints of {@link FrontendDemoEntry}, so the form and {@code parse()} cannot
 * drift.
 */
public record FrontendDemoFormVM(Map<String, Map<String, String>> constraints) {

	public static final FrontendDemoFormVM EMPTY = new FrontendDemoFormVM(FieldConstraints.of(FrontendDemoEntry.class));
}
