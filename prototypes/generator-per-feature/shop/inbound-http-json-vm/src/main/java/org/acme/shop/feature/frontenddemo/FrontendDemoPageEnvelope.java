package org.acme.shop.feature.frontenddemo;

/**
 * The answer of the FrontendDemoPage route: {@code {"route":"FrontendDemoPage","vm":{…}}}. Its schema in
 * inbound-http-json-vm.yaml fixes {@code route} with a {@code const}; the browser picks the template by it.
 */
public record FrontendDemoPageEnvelope(String route, FrontendDemoPageVM vm) {

	public FrontendDemoPageEnvelope(FrontendDemoPageVM vm) {
		this("FrontendDemoPage", vm);
	}
}
