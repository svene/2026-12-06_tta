package org.acme.shop.feature.frontenddemo;

import jakarta.ws.rs.core.Response;

/**
 * The Frontend demo slice's Component routes: each answers its route's Envelope, the view model its template renders.
 * Read only. Paths, verbs and media types come from FrontendDemoUiContract, generated from inbound-http-json-vm.yaml.
 */
public class FrontendDemoUiReceiver implements FrontendDemoUiContract {

	@Override
	public Response frontendDemoPage() {
		return Response.ok(new FrontendDemoPageEnvelope(new FrontendDemoPageVM(FrontendDemoFormVM.EMPTY))).build();
	}

	@Override
	public Response frontendDemoForm() {
		return Response.ok(new FrontendDemoFormEnvelope(FrontendDemoFormVM.EMPTY)).build();
	}

	@Override
	public Response frontendDemoNotice() {
		return Response.ok(new FrontendDemoNoticeEnvelope(FrontendDemoNoticeVM.SUBMITTED)).build();
	}
}
