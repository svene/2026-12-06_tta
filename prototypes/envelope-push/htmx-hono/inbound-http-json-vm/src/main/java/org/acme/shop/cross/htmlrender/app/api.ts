import {FrontendDemoActionReceiverClient, ReservationActionReceiverClient} from "../generated/types/web-api";
import {UiEventName, UiRouteName} from "../generated/types/vm-types";
import {urlOnly} from "../infra/api-client";
import {routeHelpers} from "../infra/route-helpers";

/**
 * Every URL and event name a template uses, typed against the Java side.
 *
 * Route URLs and event names are checked against the Java UiRouteName and UiEventName enums (generated into
 * vm-types.d.ts).
 */
export const {nameUrl, nameIdUrl, eventName} = routeHelpers<UiRouteName, UiEventName>();

/*
 * Mutation URLs, from the clients typescript-generator writes into generated/types/web-api.ts, one per
 * `*ActionReceiver`. Each call turns into its URL (see infra/api-client.ts).
 */

// One instance per *ActionReceiver.
export const reservationApi = new ReservationActionReceiverClient(urlOnly);
export const frontendDemoApi = new FrontendDemoActionReceiverClient(urlOnly);
