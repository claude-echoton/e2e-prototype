package com.echoton.basis.lauf;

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

/**
 * Loopback-Endpunkt für die Runtime des laufenden Laufs. Er umgeht Basic Auth und ist stattdessen auf Loopback-Aufrufer
 * und das Token des laufenden Laufs beschränkt (ADR 0001).
 */
@Path("/intern/laeufe/{id}/ereignisse")
public class LoopbackResource {

    private static final String BEARER = "Bearer ";

    @Inject
    LaufOrchestrator orchestrator;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response empfangen(@PathParam("id") String id, @HeaderParam("Authorization") String authorization,
            @Context HttpServerRequest request, String body) {
        if (!loopback(request)) {
            throw new WebApplicationException(Response.Status.FORBIDDEN);
        }
        String token = authorization != null && authorization.startsWith(BEARER)
                ? authorization.substring(BEARER.length()).strip() : null;
        if (!orchestrator.tokenGueltig(id, token)) {
            throw new WebApplicationException(Response.Status.UNAUTHORIZED);
        }
        try {
            orchestrator.ereignisAnnehmen(id, EreignisAuswertung.lesenStreng(body));
        } catch (EreignisFehler e) {
            throw new WebApplicationException(e.getMessage(), Response.Status.BAD_REQUEST);
        }
        return Response.noContent().build();
    }

    private static boolean loopback(HttpServerRequest request) {
        try {
            return InetAddress.getByName(request.remoteAddress().host()).isLoopbackAddress();
        } catch (java.net.UnknownHostException e) {
            return false;
        }
    }
}
