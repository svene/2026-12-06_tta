package org.acme.shop.feature.frontenddemo;

/**
 * The answer of the FrontendDemoNotice route: {@code {"route":"FrontendDemoNotice","vm":{…}}}. Its schema in
 * inbound-http-json-vm.yaml fixes {@code route} with a {@code const}; the browser picks the template by it.
 */
public record FrontendDemoNoticeEnvelope(String route, FrontendDemoNoticeVM vm) {

	public FrontendDemoNoticeEnvelope(FrontendDemoNoticeVM vm) {
		this("FrontendDemoNotice", vm);
	}
}
