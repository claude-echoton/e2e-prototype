package com.echoton.basis.status;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/api/status")
public class StatusResource {

    @Inject
    BasisStatus basisStatus;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public BasisStatus.StatusResponse status() {
        return basisStatus.current();
    }
}
