package com.echoton.basis.konfiguration;

import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import java.nio.file.Path;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** Lädt die Konfiguration beim Start. Ist sie ungültig, startet die Anwendung nicht. */
@ApplicationScoped
public class KonfigurationProvider {

    private static final Logger LOG = Logger.getLogger(KonfigurationProvider.class);

    @ConfigProperty(name = "basis.config.path", defaultValue = "/config/config.yaml")
    String pfad;

    @ConfigProperty(name = "basis.secrets.path", defaultValue = "/run/secrets")
    String secretsPfad;

    @Produces
    @Startup
    @Singleton
    Konfiguration konfiguration() {
        try {
            Konfiguration k = KonfigurationLader.laden(Path.of(pfad),
                    new SecretQuelle(System.getenv(), Path.of(secretsPfad)));
            LOG.infof("Konfiguration geladen: %s, %d Personas", pfad, k.personas().size());
            return k;
        } catch (KonfigurationException e) {
            LOG.error(e.getMessage());
            throw e;
        }
    }
}
