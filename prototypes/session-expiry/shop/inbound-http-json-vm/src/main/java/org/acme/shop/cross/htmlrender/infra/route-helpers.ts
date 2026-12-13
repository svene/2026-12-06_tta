import {basePath} from "./api-client";

/**
 * The helpers templates name routes and events with, typed by the app's name unions (see app/api.ts), so a
 * misspelled or renamed route or event breaks `tsc --noEmit`. Infra knows only that names are strings.
 */
export const routeHelpers = <RouteName extends string, EventName extends string>() => ({
	/** The URL of a component route without parameters. */
	nameUrl: (name: RouteName): string =>
		`${basePath}uiroute/${name}`,

	/** The URL of a component route for one entity. */
	nameIdUrl: (name: RouteName, id: number | string): string =>
		`${basePath}uiroute/${name}?id=${encodeURIComponent(id)}`,

	/** An event name for `hx-trigger`. */
	eventName: (name: EventName): string => name,
});
