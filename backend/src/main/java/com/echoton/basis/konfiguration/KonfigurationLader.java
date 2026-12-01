package com.echoton.basis.konfiguration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Liest und validiert die YAML-Konfiguration. Sammelt alle Verstöße in einer {@link KonfigurationException}. */
public final class KonfigurationLader {

    private static final int DEFAULT_RETENTION_TAGE = 30;
    private static final int DEFAULT_ZEITLIMIT_MINUTEN = 10;
    private static final Set<String> TOP_LEVEL = Set.of(
            "appUrl", "idpUrl", "allowlist", "basicAuth", "personas", "retentionTage",
            "szenarioZeitlimitMinuten", "draftSichtbar", "artefakteAufzeichnen", "supportEmail", "stammdaten",
            "datenbankZugang");

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    private KonfigurationLader() {
    }

    public static Konfiguration laden(Path datei, SecretQuelle secrets) {
        if (!Files.isRegularFile(datei)) {
            throw new KonfigurationException(List.of("Konfigurationsdatei nicht gefunden: " + datei));
        }
        String yaml;
        try {
            yaml = Files.readString(datei, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new KonfigurationException(List.of("Konfigurationsdatei nicht lesbar: " + datei));
        }
        return parsen(yaml, secrets);
    }

    public static Konfiguration parsen(String yaml, SecretQuelle secrets) {
        JsonNode wurzel;
        try {
            wurzel = YAML.readTree(yaml);
        } catch (com.fasterxml.jackson.core.JacksonException e) {
            throw new KonfigurationException(List.of("YAML nicht lesbar: " + e.getOriginalMessage()));
        }
        if (wurzel == null || !wurzel.isObject()) {
            throw new KonfigurationException(List.of("Die Konfiguration muss ein YAML-Objekt sein"));
        }

        List<String> fehler = new ArrayList<>();
        wurzel.fieldNames().forEachRemaining(name -> {
            if (!TOP_LEVEL.contains(name)) {
                fehler.add("Unbekannter Schlüssel '" + name + "'");
            }
        });

        URI appUrl = url(wurzel, "appUrl", fehler);
        URI idpUrl = url(wurzel, "idpUrl", fehler);
        List<URI> allowlist = allowlist(wurzel, fehler);
        if (appUrl != null && !erlaubt(appUrl, allowlist)) {
            fehler.add("appUrl " + appUrl + " steht nicht in der Allowlist");
        }
        if (idpUrl != null && !erlaubt(idpUrl, allowlist)) {
            fehler.add("idpUrl " + idpUrl + " steht nicht in der Allowlist");
        }
        Konfiguration.BasicAuth basicAuth = basicAuth(wurzel, secrets, fehler);
        List<Konfiguration.Persona> personas = personas(wurzel, secrets, fehler);
        int retention = ganzzahl(wurzel, "retentionTage", DEFAULT_RETENTION_TAGE, fehler);
        int zeitlimit = ganzzahl(wurzel, "szenarioZeitlimitMinuten", DEFAULT_ZEITLIMIT_MINUTEN, fehler);
        boolean draft = wahrheitswert(wurzel, "draftSichtbar", false, fehler);
        boolean artefakte = wahrheitswert(wurzel, "artefakteAufzeichnen", true, fehler);
        String supportEmail = supportEmail(wurzel, fehler);
        List<String> stammdaten = stammdaten(wurzel, fehler);
        boolean datenbankZugang = wahrheitswert(wurzel, "datenbankZugang", false, fehler);

        if (!fehler.isEmpty()) {
            throw new KonfigurationException(fehler);
        }
        return new Konfiguration(appUrl, idpUrl, allowlist, basicAuth, personas, retention, zeitlimit, draft,
                artefakte, supportEmail, stammdaten, datenbankZugang);
    }

    /** Eine URL ist erlaubt, wenn Schema, Host und Port eines Eintrags passen und der Pfad darunter liegt. */
    static boolean erlaubt(URI url, List<URI> allowlist) {
        return allowlist.stream().anyMatch(eintrag -> passt(url, eintrag));
    }

    private static boolean passt(URI url, URI eintrag) {
        if (!eintrag.getScheme().equalsIgnoreCase(url.getScheme())
                || !eintrag.getHost().equalsIgnoreCase(url.getHost())
                || port(eintrag) != port(url)) {
            return false;
        }
        String basis = eintrag.getPath() == null ? "" : eintrag.getPath();
        if (basis.isEmpty() || basis.equals("/")) {
            return true;
        }
        String basisOhneSchluss = basis.endsWith("/") ? basis.substring(0, basis.length() - 1) : basis;
        String pfad = url.getPath() == null ? "" : url.getPath();
        return pfad.equals(basisOhneSchluss) || pfad.startsWith(basisOhneSchluss + "/");
    }

    private static int port(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static URI url(JsonNode knoten, String feld, List<String> fehler) {
        JsonNode wert = knoten.get(feld);
        if (wert == null || wert.isNull() || !wert.isTextual() || wert.asText().isBlank()) {
            fehler.add("'" + feld + "' fehlt oder ist leer");
            return null;
        }
        return uriPruefen(feld, wert.asText().strip(), fehler);
    }

    private static URI uriPruefen(String bezeichnung, String text, List<String> fehler) {
        try {
            URI uri = new URI(text);
            boolean schemaOk = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
            if (!schemaOk || uri.getHost() == null) {
                fehler.add("'" + bezeichnung + "' ist keine gültige http(s)-URL: " + text);
                return null;
            }
            if (uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || pfadVerdaechtig(uri.getRawPath())) {
                fehler.add("'" + bezeichnung + "' darf keine Zugangsdaten, Query, Fragment, relative oder kodierte Pfadsegmente enthalten");
                return null;
            }
            return uri;
        } catch (java.net.URISyntaxException e) {
            fehler.add("'" + bezeichnung + "' ist keine gültige http(s)-URL: " + text);
            return null;
        }
    }

    private static boolean pfadVerdaechtig(String rawPfad) {
        if (rawPfad == null) {
            return false;
        }
        String klein = rawPfad.toLowerCase(java.util.Locale.ROOT);
        return klein.contains("%") || klein.contains(";") || klein.contains("\\")
                || java.util.Arrays.asList(klein.split("/")).contains("..")
                || java.util.Arrays.asList(klein.split("/")).contains(".");
    }

    private static List<URI> allowlist(JsonNode wurzel, List<String> fehler) {
        JsonNode knoten = wurzel.get("allowlist");
        if (knoten == null || !knoten.isArray() || knoten.isEmpty()) {
            fehler.add("'allowlist' fehlt oder ist leer");
            return List.of();
        }
        List<URI> ergebnis = new ArrayList<>();
        for (int i = 0; i < knoten.size(); i++) {
            JsonNode eintrag = knoten.get(i);
            if (!eintrag.isTextual()) {
                fehler.add("'allowlist[" + i + "]' muss eine URL sein");
                continue;
            }
            URI uri = uriPruefen("allowlist[" + i + "]", eintrag.asText().strip(), fehler);
            if (uri != null) {
                ergebnis.add(uri);
            }
        }
        return ergebnis;
    }

    private static Konfiguration.BasicAuth basicAuth(JsonNode wurzel, SecretQuelle secrets, List<String> fehler) {
        JsonNode knoten = wurzel.get("basicAuth");
        if (knoten == null || !knoten.isObject()) {
            fehler.add("'basicAuth' fehlt (benutzerRef und passwortRef erwartet)");
            return null;
        }
        unbekannteSchluessel(knoten, Set.of("benutzerRef", "passwortRef"), "basicAuth", fehler);
        String benutzer = secret(knoten, "benutzerRef", "basicAuth", secrets, fehler);
        String passwort = secret(knoten, "passwortRef", "basicAuth", secrets, fehler);
        return benutzer == null || passwort == null ? null : new Konfiguration.BasicAuth(benutzer, passwort);
    }

    private static List<Konfiguration.Persona> personas(JsonNode wurzel, SecretQuelle secrets, List<String> fehler) {
        JsonNode knoten = wurzel.get("personas");
        if (knoten == null || knoten.isNull()) {
            return List.of();
        }
        if (!knoten.isArray()) {
            fehler.add("'personas' muss eine Liste sein");
            return List.of();
        }
        List<Konfiguration.Persona> ergebnis = new ArrayList<>();
        Set<String> namen = new HashSet<>();
        for (int i = 0; i < knoten.size(); i++) {
            JsonNode p = knoten.get(i);
            String ort = "personas[" + i + "]";
            if (!p.isObject()) {
                fehler.add("'" + ort + "' muss ein Objekt sein");
                continue;
            }
            unbekannteSchluessel(p, Set.of("name", "rolle", "benutzername", "passwortRef"), ort, fehler);
            String name = text(p, "name", ort, fehler);
            String rolle = text(p, "rolle", ort, fehler);
            String benutzername = text(p, "benutzername", ort, fehler);
            String passwort = secret(p, "passwortRef", ort, secrets, fehler);
            if (name != null && !namen.add(name)) {
                fehler.add("Persona '" + name + "' ist doppelt definiert");
            }
            if (name != null && rolle != null && benutzername != null && passwort != null) {
                ergebnis.add(new Konfiguration.Persona(name, rolle, benutzername, passwort));
            }
        }
        return ergebnis;
    }

    private static String text(JsonNode knoten, String feld, String ort, List<String> fehler) {
        JsonNode wert = knoten.get(feld);
        if (wert == null || !wert.isTextual() || wert.asText().isBlank()) {
            fehler.add("'" + ort + "." + feld + "' fehlt oder ist leer");
            return null;
        }
        return wert.asText().strip();
    }

    private static String secret(JsonNode knoten, String feld, String ort, SecretQuelle secrets, List<String> fehler) {
        String referenz = text(knoten, feld, ort, fehler);
        if (referenz == null) {
            return null;
        }
        try {
            return secrets.aufloesen(referenz).orElseGet(() -> {
                fehler.add("'" + ort + "." + feld + "': Secret '" + referenz + "' ist nicht gesetzt");
                return null;
            });
        } catch (IllegalArgumentException e) {
            fehler.add("'" + ort + "." + feld + "': " + e.getMessage());
            return null;
        }
    }

    private static void unbekannteSchluessel(JsonNode knoten, Set<String> erlaubt, String ort, List<String> fehler) {
        knoten.fieldNames().forEachRemaining(name -> {
            if (!erlaubt.contains(name)) {
                fehler.add("Unbekannter Schlüssel '" + ort + "." + name + "'");
            }
        });
    }

    private static int ganzzahl(JsonNode wurzel, String feld, int standard, List<String> fehler) {
        JsonNode wert = wurzel.get(feld);
        if (wert == null || wert.isNull()) {
            return standard;
        }
        if (!wert.isInt() || wert.asInt() < 1) {
            fehler.add("'" + feld + "' muss eine ganze Zahl >= 1 sein");
            return standard;
        }
        return wert.asInt();
    }

    private static List<String> stammdaten(JsonNode wurzel, List<String> fehler) {
        JsonNode knoten = wurzel.get("stammdaten");
        if (knoten == null || knoten.isNull()) {
            return List.of();
        }
        if (!knoten.isArray()) {
            fehler.add("'stammdaten' muss eine Liste von Namen sein");
            return List.of();
        }
        List<String> ergebnis = new ArrayList<>();
        for (int i = 0; i < knoten.size(); i++) {
            JsonNode eintrag = knoten.get(i);
            if (!eintrag.isTextual() || eintrag.asText().isBlank()) {
                fehler.add("'stammdaten[" + i + "]' muss ein Name sein");
            } else {
                ergebnis.add(eintrag.asText().strip());
            }
        }
        return List.copyOf(ergebnis);
    }

    private static String supportEmail(JsonNode wurzel, List<String> fehler) {
        JsonNode wert = wurzel.get("supportEmail");
        if (wert == null || wert.isNull()) {
            return null;
        }
        if (!wert.isTextual() || !wert.asText().strip().matches("[^@\\s,;<>?&=]+@[^@\\s,;<>?&=]+")) {
            fehler.add("'supportEmail' muss eine einzelne E-Mail-Adresse sein");
            return null;
        }
        return wert.asText().strip();
    }

    private static boolean wahrheitswert(JsonNode wurzel, String feld, boolean standard, List<String> fehler) {
        JsonNode wert = wurzel.get(feld);
        if (wert == null || wert.isNull()) {
            return standard;
        }
        if (!wert.isBoolean()) {
            fehler.add("'" + feld + "' muss true oder false sein");
            return standard;
        }
        return wert.asBoolean();
    }
}
