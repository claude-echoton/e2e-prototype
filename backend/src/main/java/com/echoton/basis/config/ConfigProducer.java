package com.echoton.basis.config;

import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import java.nio.file.Path;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** Loads the configuration at startup. If it is invalid, the application does not start. */
@ApplicationScoped
public class ConfigProducer {

    private static final Logger LOG = Logger.getLogger(ConfigProducer.class);

    @ConfigProperty(name = "basis.config.path", defaultValue = "/config/config.yaml")
    String path;

    @ConfigProperty(name = "basis.secrets.path", defaultValue = "/run/secrets")
    String secretsPath;

    @Produces
    @Startup
    @Singleton
    Config config() {
        try {
            Config k = ConfigLoader.load(Path.of(path),
                    new SecretSource(System.getenv(), Path.of(secretsPath)));
            LOG.infof("Configuration loaded: %s, %d personas", path, k.personas().size());
            return k;
        } catch (ConfigException e) {
            LOG.error(e.getMessage());
            throw e;
        }
    }
}
