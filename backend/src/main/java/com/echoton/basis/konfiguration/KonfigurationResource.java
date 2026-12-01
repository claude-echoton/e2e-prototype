package com.echoton.basis.konfiguration;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

/** Nicht-geheime Sicht auf die Konfiguration. */
@Path("/api/config")
public class KonfigurationResource {

    @Inject
    Konfiguration konfiguration;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Oeffentlich lesen() {
        return new Oeffentlich(
                konfiguration.appUrl().toString(),
                konfiguration.idpUrl().toString(),
                konfiguration.personas().stream()
                        .map(p -> new PersonaAnsicht(p.name(), p.role(), p.username()))
                        .toList(),
                konfiguration.retentionDays(),
                konfiguration.scenarioTimeLimitMinutes(),
                konfiguration.draftVisible(),
                konfiguration.supportEmail());
    }

    public record Oeffentlich(
            String appUrl,
            String idpUrl,
            List<PersonaAnsicht> personas,
            int retentionDays,
            int scenarioTimeLimitMinutes,
            boolean draftVisible,
            String supportEmail) {
    }

    public record PersonaAnsicht(String name, String role, String username) {
    }
}
