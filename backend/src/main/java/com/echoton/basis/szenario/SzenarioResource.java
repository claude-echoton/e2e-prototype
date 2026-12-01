package com.echoton.basis.szenario;

import com.echoton.basis.paket.PaketHolder;
import com.echoton.basis.paket.Szenario;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

@Path("/api/szenarien")
public class SzenarioResource {

    @Inject
    PaketHolder paketHolder;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public List<Szenario> szenarien() {
        return paketHolder.sichtbareSzenarien();
    }
}
