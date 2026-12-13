import {registerErrorRules} from "./error-rules";
import {registerFormProblemsExtension} from "./form-problems";

/**
 * The browser bundle (esbuild entry, /assets/<version>/js/front.js): htmx's error rules and the form-problems
 * extension. It renders nothing: the Front server answers HTML, so there are no templates, no route table and no
 * Accept rewrite here.
 */
registerErrorRules();
registerFormProblemsExtension();
