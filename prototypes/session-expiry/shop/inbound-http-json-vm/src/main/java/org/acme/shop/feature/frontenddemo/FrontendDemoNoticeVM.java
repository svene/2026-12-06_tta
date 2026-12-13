package org.acme.shop.feature.frontenddemo;

/**
 * View model of the FrontendDemoNotice route: the text shown after a successful submit. The page stores nothing, so
 * the notice is the only trace of it.
 */
public record FrontendDemoNoticeVM(String text) {

	public static final FrontendDemoNoticeVM SUBMITTED = new FrontendDemoNoticeVM("Submitted. Nothing was stored.");
}
