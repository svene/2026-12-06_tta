package org.acme.shop.cross.htmlrender.infra;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.ext.Provider;

/**
 * Names the server's Bundle version in every answer to htmx, from a Component route or an Action, errors included
 * ({@code TTA-Bundle: <hash>}). A page that was open during a deploy sees from it that its templates are old, and loads
 * itself again instead of rendering the answer (the {@code hono} extension, hx-hono.ts).
 * <p>
 * htmx marks its requests with {@code HX-Request}. The path would not do: an Action's URL looks like any other, and an
 * old page may ask for a Component route that is gone. A caller of the REST API sends no such header, so its answers
 * stay as they are. The shell needs no version: it names its bundle.
 */
@Provider
public class BundleVersionFilter implements ContainerResponseFilter {

    public static final String TTA_BUNDLE = "TTA-Bundle";

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        boolean shell = MediaType.TEXT_HTML_TYPE.isCompatible(response.getMediaType());
        if ("true".equals(request.getHeaderString("HX-Request")) && !shell) {
            response.getHeaders().putSingle(TTA_BUNDLE, Shell.bundleVersion());
        }
    }
}
