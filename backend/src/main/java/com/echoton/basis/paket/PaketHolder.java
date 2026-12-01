package com.echoton.basis.paket;

import com.echoton.basis.konfiguration.Konfiguration;
import com.echoton.basis.lauf.ProtokollRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Lädt das Testpaket beim Start. Ein ungültiges oder mit der Runtime inkompatibles Paket bricht den Start mit klarer
 * Meldung ab. Fehlt ein von offenen Protokollen referenzierter Undo-Handler, warnt der Start im Log.
 */
@ApplicationScoped
public class PaketHolder {

    private static final Logger LOG = Logger.getLogger(PaketHolder.class);

    @ConfigProperty(name = "basis.paket.verzeichnis")
    String verzeichnis;

    /** package.json der Runtime-Bibliothek, einzige Quelle der Runtime-Version. */
    @ConfigProperty(name = "basis.runtime.package-json")
    String runtimePackageJson;

    @Inject
    Konfiguration konfiguration;

    @Inject
    ProtokollRepository protokoll;

    @Inject
    ObjectMapper json;

    private volatile Testpaket paket;
    private volatile String runtimeVersion;

    void beimStart(@Observes StartupEvent event) {
        runtimeVersion = runtimeVersionLesen(Path.of(runtimePackageJson));
        try {
            paket = new PaketLoader().laden(Path.of(verzeichnis), runtimeVersion);
        } catch (PaketFehler e) {
            LOG.error(e.getMessage());
            throw e;
        }
        LOG.infof("Testpaket geladen: %s %s (Runtime %s), %d Szenarien", paket.name(), paket.version(), runtimeVersion,
                paket.szenarien().size());
        try {
            undoWarnungen().forEach(w -> LOG.warn("Paket-Update: " + w));
        } catch (RuntimeException e) {
            LOG.warn("Undo-Handler konnten nicht geprüft werden: " + e.getMessage());
        }
    }

    private String runtimeVersionLesen(Path datei) {
        try {
            JsonNode version = json.readTree(datei.toFile()).path("version");
            String text = version.asText("");
            Versionsspanne.Version.parse(text);
            return text;
        } catch (IOException | IllegalArgumentException e) {
            throw new PaketFehler("Runtime-Version nicht lesbar aus " + datei.toAbsolutePath() + ": " + e.getMessage(), e);
        }
    }

    public Testpaket paket() {
        return paket;
    }

    public String runtimeVersion() {
        return runtimeVersion;
    }

    /** Szenarien, die die UI zeigt: released, und draft nur bei {@code draftSichtbar}. */
    public List<Szenario> sichtbareSzenarien() {
        return paket.szenarien().stream().filter(this::sichtbar).toList();
    }

    public boolean sichtbar(Szenario szenario) {
        return szenario.status() == Freigabe.RELEASED || konfiguration.draftSichtbar();
    }

    /** Warnungen zu Undo-Handlern, die offene Protokolle brauchen, das Paket aber nicht mehr enthält. */
    public List<String> undoWarnungen() {
        return UndoHandlerPruefung.warnungen(Path.of(verzeichnis), protokoll.offeneHandler());
    }
}
