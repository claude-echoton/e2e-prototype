package com.echoton.basis.config;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

/** Non-secret view of the configuration. */
@Path("/api/config")
public class ConfigResource {

    @Inject
    Config config;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public PublicConfig read() {
        return new PublicConfig(
                config.appUrl().toString(),
                config.idpUrl().toString(),
                config.personas().stream()
                        .map(p -> new PersonaView(p.name(), p.role(), p.username()))
                        .toList(),
                config.retentionDays(),
                config.scenarioTimeLimitMinutes(),
                config.draftVisible(),
                config.supportEmail());
    }

    public record PublicConfig(
            String appUrl,
            String idpUrl,
            List<PersonaView> personas,
            int retentionDays,
            int scenarioTimeLimitMinutes,
            boolean draftVisible,
            String supportEmail) {
    }

    public record PersonaView(String name, String role, String username) {
    }
}
