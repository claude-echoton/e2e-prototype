package com.echoton.basis.paket;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.nio.file.Path;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Lädt das Testpaket beim Start. Ein ungültiges Paket bricht den Start mit klarer Meldung ab. */
@ApplicationScoped
public class PaketHolder {

    @ConfigProperty(name = "basis.paket.verzeichnis")
    String verzeichnis;

    private volatile Testpaket paket;

    void beimStart(@Observes StartupEvent event) {
        paket = new PaketLoader().laden(Path.of(verzeichnis));
    }

    public Testpaket paket() {
        return paket;
    }
}
