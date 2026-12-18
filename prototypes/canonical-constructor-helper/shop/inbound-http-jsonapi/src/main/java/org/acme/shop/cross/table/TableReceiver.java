package org.acme.shop.cross.table;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Inbound adapter of the tables: answers which table is free and who sits at the others, from {@link TableHandler}.
 * In cross, like the tables themselves: the reservation and order slices change them, and both may read them.
 */
@RunOnVirtualThread
@Path("/api")
public class TableReceiver {

    @Inject
    TableHandler tableHandler;

    @GET
    @Path("/tables")
    @Produces(MediaType.APPLICATION_JSON)
    public Response tables() {
        return Response.ok(tableHandler.tables().stream().map(TableJson::of).toList()).build();
    }
}
