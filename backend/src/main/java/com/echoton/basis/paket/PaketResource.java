package com.echoton.basis.paket;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

/** Metadaten des geladenen Pakets und Hinweise zum Update. */
@Path("/api/package")
public class PaketResource {

    @Inject
    PaketHolder paketHolder;

    public record Antwort(String name, String version, String runtime, String runtimeVersion, List<String> warnings) {
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Antwort paket() {
        Testpaket p = paketHolder.paket();
        return new Antwort(p.name(), p.version(), p.runtime(), paketHolder.runtimeVersion(), paketHolder.undoWarnungen());
    }
}
