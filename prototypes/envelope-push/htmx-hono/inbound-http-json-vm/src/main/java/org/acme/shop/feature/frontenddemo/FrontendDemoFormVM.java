package org.acme.shop.feature.frontenddemo;

import java.util.Map;

/**
 * View model of the FrontendDemoForm route: the Field constraints, input attributes per field name, which the
 * template spreads onto each input with {@code attrs(...)} so the browser blocks what it can before a request is
 * sent. The rule across fields ("to after from") and the Business rule are not among them: only the server checks
 * those. Here they mirror FrontendDemoActionReceiver.validate by hand; the validation Technique reads them from the
 * domain value's constraints (FieldConstraints.of).
 */
public record FrontendDemoFormVM(Map<String, Map<String, String>> constraints) {

	public static final FrontendDemoFormVM EMPTY = new FrontendDemoFormVM(Map.of(
		"name", Map.of("required", "", "maxlength", "20"),
		"quantity", Map.of("type", "number", "inputmode", "numeric", "step", "1", "min", "1", "max", "10"),
		"from", Map.of("type", "date", "required", ""),
		"to", Map.of("type", "date", "required", "")));
}
