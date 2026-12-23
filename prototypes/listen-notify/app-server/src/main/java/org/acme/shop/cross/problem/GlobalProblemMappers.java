package org.acme.shop.cross.problem;

import io.github.svene.tta.http.ProblemDetail;
import io.github.svene.tta.http.ProblemResponse;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * The errors no Receiver method sees, for every resource of the application: any {@code WebApplicationException}
 * with its own status (an unknown path's {@code 404}, a wrong method's {@code 405}, a {@code 406}, a {@code 415},
 * ...) and anything else thrown ({@code 500}). A JSON caller, one whose {@code Accept} header names
 * {@code application/json} or {@code application/problem+json}, gets {@link ProblemDetail problem details} of the
 * type {@code about:blank} from {@link ProblemResponse#aboutBlank}; any other caller (a browser asking for HTML,
 * say) gets the response it got before. A mapper declared inside a resource class, such as a receiver's
 * unreadable-body mappers, takes precedence.
 */
public class GlobalProblemMappers {

    private static final Logger LOG = Logger.getLogger(GlobalProblemMappers.class);

    /** A server error among them is logged; its body never contains the exception. */
    @ServerExceptionMapper
    public Response mapWebApplicationException(WebApplicationException e, HttpHeaders headers) {
        if (e.getResponse().getStatus() >= 500) {
            LOG.error("SERVER_ERROR", e);
        }
        return jsonCaller(headers) ? ProblemResponse.aboutBlank(e.getResponse().getStatusInfo()) : e.getResponse();
    }

    /** Logs the exception; the body never contains it. */
    @ServerExceptionMapper
    public Response mapServerError(Throwable e, HttpHeaders headers) {
        LOG.error("SERVER_ERROR", e);
        return jsonCaller(headers) ? ProblemResponse.aboutBlank(Response.Status.INTERNAL_SERVER_ERROR) : Response.serverError().build();
    }

    /** A wildcard ({@code *}{@code /*}) does not count: it is what a browser sends next to {@code text/html}. */
    static boolean jsonCaller(HttpHeaders headers) {
        return headers.getAcceptableMediaTypes().stream().anyMatch(type -> !type.isWildcardSubtype()
            && type.getType().equals("application")
            && (type.getSubtype().equals("json") || type.getSubtype().equals("problem+json")));
    }
}
