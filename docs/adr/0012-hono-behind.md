# The Hono templates may also render behind the system

A project that wants server-rendered HTML from its Hono templates may run them on a [Render server](../../GLOSSARY.md#ui): a Hono process that the system's server calls for its HTML ([Hono behind](../techniques/hono-behind/README.md)). This adds to [ADR 0006](0006-hono-in-front.md) and does not replace it: [Hono in front](../techniques/hono-in-front/README.md) stays a Technique, and a project picks one of the two ([Choosing a UI approach](../techniques/choosing-a-ui.md)).

ADR 0006 rejected this order because "its Receivers answer HTML, so its JSON API and the Technology change". That does not hold with this design. **The same URL answers HTML or JSON.** A filter pair in the system's UI module sees that a caller asks for `text/html`, lets the Receiver answer its [Envelope](../../GLOSSARY.md#ui) as before, and has the Render server turn the Envelope into HTML. Every other caller gets the JSON. The Receivers, their wire tests and an OpenAPI spec of the Component routes stay as they are. A prototype confirmed it, without and with OpenAPI ([#88](https://github.com/svene/2026-12-06_tta/issues/88)).

What it buys, compared with Hono in front:

- no request goes through a proxy: no pass-through to keep verbatim, no forwarded headers to rebuild, and the standard Quarkus configuration behind an Ingress;
- the Render server gets data that is already authorised and no credentials;
- a whole page can be tested without a browser, as the JSON of its [Page envelope](../../GLOSSARY.md#ui).

What it costs:

- more code on the Java side: the filters, the page assembly, the client and the static error pages, about 330 lines in the prototype, while the Hono server shrank from 323 to 55;
- behaviour hidden from the Receivers: one URL with two representations, of which the spec documents only the JSON;
- with OpenAPI, a path in the spec and a Receiver method per page, and a page that shows parts of two feature slices needs a second request.

It is no more robust than Hono in front. In one pod, a crashed Render server takes the system out of the Service too, since a pod is ready only while all its containers are. Two runtimes, the extra hop and version skew come out about the same.

Undoing it means moving the templates to another place that runs them, removing the filters and the page assembly, and changing the deployment. The browser notices nothing, since it already talks to the system. The Scaffolder generates only Hono in front so far; it was decided separately, on 2026-12-22, that it will generate this one too ([svene/2026-11-29_tta-scaffolder#98](https://github.com/svene/2026-11-29_tta-scaffolder/issues/98)).

## Considered options

- **A response filter alone.** The Receivers produce JSON and htmx asks for `text/html`, so JAX-RS would answer `406` before the filter runs. The request filter has to change `Accept` before the matching.
- **The Render server fetches the Envelopes itself.** It would need the user's credentials and call back into the system; that is Hono in front with a detour.
- **An outbound module with an SPI for rendering.** Rendering is how this one inbound module answers. The core does not need it, so it is no outbound port.
- **Rendering in the browser when the Render server is down.** Two ways to render the same page, for a failure that takes the pod out of service anyway.
- **With OpenAPI, the list of pages generated from `pages.ts`**, as in the prototype. It makes TypeScript the source of a Java fact; a Java constant checked against the spec does not.
- **With OpenAPI, an exception to the slice rules for page Receivers**, so that one page method may use two slices. [ADR 0008](0008-contracts-in-their-feature-slice.md) made those rules hold without exception.
