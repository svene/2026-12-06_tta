import {registerFormProblemsExtension} from "../infra/form-problems";
import {registerHonoExtension} from "../infra/hx-hono";
import {routes} from "./routes";

/**
 * The esbuild entry: registers the `hono` htmx extension with this app's routes, then `form-problems`, which shows a
 * form's problem details on its fields once `hono` has stopped their swap.
 */
registerHonoExtension(routes);
registerFormProblemsExtension();
