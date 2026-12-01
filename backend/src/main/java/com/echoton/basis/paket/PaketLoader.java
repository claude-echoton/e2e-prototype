package com.echoton.basis.paket;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Liest das Manifest eines Testpakets samt Szenariotexten. */
public class PaketLoader {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public Testpaket laden(Path verzeichnis) {
        Path manifestDatei = verzeichnis.resolve("manifest.yaml");
        if (!Files.isRegularFile(manifestDatei)) {
            throw new PaketFehler("Testpaket ungültig: manifest.yaml fehlt in " + verzeichnis.toAbsolutePath());
        }
        JsonNode manifest = lesen(manifestDatei);
        String name = pflichtText(manifest.path("paket"), "name", "paket.name");
        String version = pflichtText(manifest.path("paket"), "version", "paket.version");
        JsonNode szenarienKnoten = manifest.path("szenarien");
        if (!szenarienKnoten.isArray()) {
            throw new PaketFehler("Manifest ungültig: 'szenarien' muss eine Liste sein");
        }
        List<Szenario> szenarien = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        int index = 0;
        for (JsonNode knoten : szenarienKnoten) {
            String ort = "szenarien[" + index++ + "]";
            String id = pflichtText(knoten, "id", ort + ".id");
            if (!ids.add(id)) {
                throw new PaketFehler("Manifest ungültig: Szenario-ID '" + id + "' kommt doppelt vor");
            }
            ort = "Szenario '" + id + "'";
            String titel = pflichtText(knoten, "titel", ort + ": titel");
            List<String> pfad = textListe(knoten.path("pfad"), ort + ": pfad", true);
            List<String> tags = textListe(knoten.path("tags"), ort + ": tags", false);
            String textPfad = pflichtText(knoten, "text", ort + ": text");
            String spec = knoten.path("spec").isMissingNode() ? null : pflichtText(knoten, "spec", ort + ": spec");
            if (spec != null) {
                paketDatei(verzeichnis, spec, "Code-Datei", ort);
            }
            Integer zeitlimit = zeitlimitMinuten(knoten.path("zeitlimitMinuten"), ort);
            boolean datenModus = datenModus(knoten.path("datenModus"), ort);
            szenarien.add(new Szenario(id, titel, pfad, tags, szenariotext(verzeichnis, textPfad, ort), spec,
                    zeitlimit, datenModus, reversibilitaet(knoten.path("reversibilitaet"), ort),
                    voraussetzungen(knoten.path("voraussetzungen"), ort)));
        }
        return new Testpaket(name, version, List.copyOf(szenarien));
    }

    private Reversibilitaet reversibilitaet(JsonNode knoten, String ort) {
        if (knoten.isMissingNode() || knoten.isNull()) {
            return Reversibilitaet.NICHT_MOEGLICH;
        }
        Reversibilitaet wert = knoten.isTextual() ? Reversibilitaet.von(knoten.asText()) : null;
        if (wert == null) {
            throw new PaketFehler("Manifest ungültig: " + ort
                    + ": reversibilitaet muss vollstaendig, teilweise oder nicht-moeglich sein");
        }
        return wert;
    }

    private Voraussetzungen voraussetzungen(JsonNode knoten, String ort) {
        if (knoten.isMissingNode() || knoten.isNull()) {
            return Voraussetzungen.KEINE;
        }
        if (!knoten.isObject()) {
            throw new PaketFehler("Manifest ungültig: " + ort + ": voraussetzungen muss eine Map sein");
        }
        JsonNode datenbank = knoten.path("datenbank");
        if (!datenbank.isMissingNode() && !datenbank.isNull() && !datenbank.isBoolean()) {
            throw new PaketFehler("Manifest ungültig: " + ort + ": voraussetzungen.datenbank muss true oder false sein");
        }
        return new Voraussetzungen(textListe(knoten.path("personas"), ort + ": voraussetzungen.personas", false),
                textListe(knoten.path("stammdaten"), ort + ": voraussetzungen.stammdaten", false),
                datenbank.asBoolean(false));
    }

    private boolean datenModus(JsonNode knoten, String ort) {
        if (knoten.isMissingNode() || knoten.isNull()) {
            return true;
        }
        if (!knoten.isBoolean()) {
            throw new PaketFehler("Manifest ungültig: " + ort + ": datenModus muss true oder false sein");
        }
        return knoten.asBoolean();
    }

    private Integer zeitlimitMinuten(JsonNode knoten, String ort) {
        if (knoten.isMissingNode() || knoten.isNull()) {
            return null;
        }
        if (!knoten.isInt() || knoten.asInt() < 1) {
            throw new PaketFehler("Manifest ungültig: " + ort + ": zeitlimitMinuten muss eine ganze Zahl ab 1 sein");
        }
        return knoten.asInt();
    }

    private JsonNode lesen(Path datei) {
        try {
            JsonNode knoten = YAML.readTree(Files.readString(datei, StandardCharsets.UTF_8));
            if (knoten == null || !knoten.isObject()) {
                throw new PaketFehler("Manifest ungültig: " + datei + " ist leer oder keine YAML-Map");
            }
            return knoten;
        } catch (IOException e) {
            throw new PaketFehler("Manifest ungültig: " + datei + " nicht lesbar: " + e.getMessage(), e);
        }
    }

    private String pflichtText(JsonNode eltern, String feld, String beschreibung) {
        JsonNode wert = eltern.path(feld);
        if (!wert.isValueNode() || wert.isNull() || wert.asText().isBlank()) {
            throw new PaketFehler("Manifest ungültig: Pflichtfeld '" + beschreibung + "' fehlt oder ist leer");
        }
        return wert.asText();
    }

    private List<String> textListe(JsonNode knoten, String beschreibung, boolean pflicht) {
        if (knoten.isMissingNode() || knoten.isNull()) {
            if (pflicht) {
                throw new PaketFehler("Manifest ungültig: Pflichtfeld '" + beschreibung + "' fehlt");
            }
            return List.of();
        }
        if (!knoten.isArray()) {
            throw new PaketFehler("Manifest ungültig: '" + beschreibung + "' muss eine Liste sein");
        }
        List<String> werte = new ArrayList<>();
        for (JsonNode eintrag : knoten) {
            if (!eintrag.isValueNode() || eintrag.isNull() || eintrag.asText().isBlank()) {
                throw new PaketFehler("Manifest ungültig: '" + beschreibung + "' enthält einen leeren Eintrag");
            }
            werte.add(eintrag.asText());
        }
        if (pflicht && werte.isEmpty()) {
            throw new PaketFehler("Manifest ungültig: '" + beschreibung + "' darf nicht leer sein");
        }
        return List.copyOf(werte);
    }

    private String szenariotext(Path verzeichnis, String textPfad, String ort) {
        Path datei = paketDatei(verzeichnis, textPfad, "Textdatei", ort);
        try {
            return Files.readString(datei, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new PaketFehler("Manifest ungültig: " + ort + ": Textdatei '" + textPfad
                    + "' nicht lesbar: " + e.getMessage(), e);
        }
    }

    private Path paketDatei(Path verzeichnis, String pfad, String art, String ort) {
        Path basis = verzeichnis.toAbsolutePath().normalize();
        Path datei = basis.resolve(pfad).normalize();
        if (!datei.startsWith(basis)) {
            throw new PaketFehler("Manifest ungültig: " + ort + ": " + art + " '" + pfad
                    + "' liegt außerhalb des Pakets");
        }
        if (!Files.isRegularFile(datei)) {
            throw new PaketFehler("Manifest ungültig: " + ort + ": " + art + " '" + pfad + "' nicht gefunden");
        }
        return datei;
    }
}
