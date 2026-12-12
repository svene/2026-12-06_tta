package org.acme.shop.feature.frontenddemo;

/**
 * The answer of the FrontendDemoForm route: {@code {"route":"FrontendDemoForm","vm":{…}}}. Its schema in
 * inbound-http-json-vm.yaml fixes {@code route} with a {@code const}; the browser picks the template by it.
 */
public record FrontendDemoFormEnvelope(String route, FrontendDemoFormVM vm) {

	public FrontendDemoFormEnvelope(FrontendDemoFormVM vm) {
		this("FrontendDemoForm", vm);
	}
}
