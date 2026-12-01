package com.echoton.basis.report;

import com.echoton.basis.konfiguration.Konfiguration;
import com.echoton.basis.lauf.Lauf;
import com.echoton.basis.lauf.LaufRepository;
import com.echoton.basis.paket.PaketHolder;
import com.echoton.basis.paket.Szenario;
import com.echoton.basis.paket.Textversion;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Stellt die Eingaben für den {@link ReportBuilder} aus Lauf, Paket und Konfiguration zusammen. */
@ApplicationScoped
public class ReportService {

    @Inject
    LaufRepository repository;
    @Inject
    PaketHolder paketHolder;
    @Inject
    Konfiguration konfiguration;

    @ConfigProperty(name = "basis.daten.pfad")
    String datenPfad;

    public void schreiben(Lauf lauf, OutputStream ziel) throws IOException {
        Szenario szenario = paketHolder.paket().szenarien().stream()
                .filter(s -> s.id().equals(lauf.szenarioId())).findFirst().orElse(null);
        new ReportBuilder().bauen(new ReportBuilder.Eingabe(lauf,
                szenario == null ? null : szenario.titel(),
                lauf.szenarioVersion() != null ? lauf.szenarioVersion()
                        : szenario == null ? null : Textversion.kurzhash(szenario.text()),
                repository.ereignisseNach(lauf.id(), 0),
                Path.of(datenPfad, "runs", lauf.id()),
                umgebung(),
                secrets()), ziel);
    }

    private List<String> secrets() {
        List<String> alle = new ArrayList<>();
        for (Konfiguration.Persona p : konfiguration.personas()) {
            alle.add(p.passwort());
        }
        return ReportBuilder.secretsMitBasicAuth(konfiguration.basicAuth().benutzer(),
                konfiguration.basicAuth().passwort(), alle);
    }

    private Map<String, Object> umgebung() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("erzeugtAm", Instant.now().toString());
        m.put("paketName", paketHolder.paket().name());
        m.put("paketVersion", paketHolder.paket().version());
        m.put("appUrl", konfiguration.appUrl().toString());
        m.put("idpUrl", konfiguration.idpUrl().toString());
        m.put("personas", konfiguration.personas().stream().map(Konfiguration.Persona::name).toList());
        m.put("szenarioZeitlimitMinuten", konfiguration.szenarioZeitlimitMinuten());
        m.put("artefakteAufzeichnen", konfiguration.artefakteAufzeichnen());
        m.put("java", System.getProperty("java.version"));
        m.put("betriebssystem", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
        return m;
    }
}
