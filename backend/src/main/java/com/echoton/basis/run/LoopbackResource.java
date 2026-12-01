package com.echoton.basis.run;

import io.vertx.core.http.HttpServerRequest;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.InetAddress;
import java.time.Instant;

/**
 * Loopback endpoint for the runtime of the running run. It bypasses Basic Auth and is instead restricted to loopback
 * callers and the token of the running run (ADR 0001).
 */
@Path("/internal/runs/{id}")
public class LoopbackResource {

    private static final String BEARER = "Bearer ";

    @Inject
    RunOrchestrator orchestrator;
    @Inject
    RunEvents events;
    @Inject
    RunLogRepository runLog;

    @POST
    @Path("events")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response receive(@PathParam("id") String id, @HeaderParam("Authorization") String authorization,
            @Context HttpServerRequest request, String body) {
        authorize(id, authorization, request);
        try {
            events.accept(id, RunEvents.Source.LOOPBACK, body);
        } catch (InvalidEventException e) {
            throw new WebApplicationException(e.getMessage(), Response.Status.BAD_REQUEST);
        }
        return Response.noContent().build();
    }

    /** Writes an undo entry into the run log. */
    @POST
    @Path("undo")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response registerUndo(@PathParam("id") String id, @HeaderParam("Authorization") String authorization,
            @Context HttpServerRequest request, String body) {
        authorize(id, authorization, request);
        try {
            UndoRequest a = UndoRequest.read(body);
            runLog.append(id, a.objectType(), a.id(), a.handler(), a.params(), Instant.now());
        } catch (InvalidEventException e) {
            throw new WebApplicationException(e.getMessage(), Response.Status.BAD_REQUEST);
        }
        return Response.noContent().build();
    }

    private void authorize(String id, String authorization, HttpServerRequest request) {
        if (!loopback(request)) {
            throw new WebApplicationException(Response.Status.FORBIDDEN);
        }
        String token = authorization != null && authorization.startsWith(BEARER)
                ? authorization.substring(BEARER.length()).strip() : null;
        if (!orchestrator.tokenValid(id, token)) {
            throw new WebApplicationException(Response.Status.UNAUTHORIZED);
        }
    }

    private static boolean loopback(HttpServerRequest request) {
        try {
            return InetAddress.getByName(request.remoteAddress().host()).isLoopbackAddress();
        } catch (java.net.UnknownHostException e) {
            return false;
        }
    }
}
