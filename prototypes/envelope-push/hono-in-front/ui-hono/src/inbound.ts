/*
 * The one place ui-hono names inbound-http-json-vm's sources: the templates, render() and the route table stay there,
 * next to the Java view models, and are imported in place. The Page table and the unions are generated there by
 * ./mvnw (process-classes): build inbound-http-json-vm before ui-hono.
 */
export {routes} from "../../inbound-http-json-vm/src/main/java/org/acme/shop/cross/htmlrender/app/routes";
export {render} from "../../inbound-http-json-vm/src/main/java/org/acme/shop/cross/htmlrender/infra/render";
export {uiPages} from "../../inbound-http-json-vm/src/main/java/org/acme/shop/cross/htmlrender/generated/types/ui-pages";
export type {UiPage, UiRouteName} from "../../inbound-http-json-vm/src/main/java/org/acme/shop/cross/htmlrender/generated/types/vm-types";
