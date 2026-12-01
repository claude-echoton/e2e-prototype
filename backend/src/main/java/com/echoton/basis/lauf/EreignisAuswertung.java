package com.echoton.basis.lauf;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Liest Ereignisse der Runtime und leitet daraus Status und Fehlerklasse eines Laufs ab. */
public final class EreignisAuswertung {

    public static final Set<String> TYPEN = Set.of("start", "schritt", "log", "ergebnis", "ende", "undo-ergebnis");
    private static final Set<String> UNDO_ERGEBNISSE = Set.of("zurueckgebaut", "uebersprungen", "fehlgeschlagen");

    private static final Set<String> ERGEBNIS_ARTEN = Set.of("id", "login", "link");
    private static final int MAX_ERGEBNIS_TEXT = 500;
    private static final Pattern HTTP_LINK = Pattern.compile("^https?://", Pattern.CASE_INSENSITIVE);

    private static final ObjectMapper JSON = new ObjectMapper();

    private EreignisAuswertung() {
    }

    public record Ergebnis(LaufStatus status, Fehlerklasse klasse, String meldung) {
    }

    /**
     * Liest eine Zeile des Kindprozesses. Zeilen, die kein Ereignis der Schnittstelle sind (freie Ausgaben des
     * Szenarios), ergeben {@code empty}. Ein Ereignis mit unbekannter Version oder Typ wirft {@link EreignisFehler}.
     */
    public static Optional<Ereignis> lesen(String zeile) {
        String text = zeile.strip();
        if (!text.startsWith("{")) {
            return Optional.empty();
        }
        JsonNode json;
        try {
            json = JSON.readTree(text);
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
        if (json == null || !json.isObject() || !json.has("basis")) {
            return Optional.empty();
        }
        return Optional.of(pruefen(json));
    }

    /** Wie {@link #lesen}, aber für Bodys des Loopback-Endpunkts: alles außer einem gültigen Ereignis ist ein Fehler. */
    public static Ereignis lesenStreng(String body) {
        try {
            JsonNode json = JSON.readTree(body);
            if (json == null || !json.isObject()) {
                throw new EreignisFehler("Ereignis muss ein JSON-Objekt sein");
            }
            return pruefen(json);
        } catch (JsonProcessingException e) {
            throw new EreignisFehler("Ereignis ist kein gültiges JSON");
        }
    }

    private static Ereignis pruefen(JsonNode json) {
        if (!json.path("basis").isInt() || json.path("basis").asInt() != Ereignis.VERSION) {
            throw new EreignisFehler("Ereignis-Version nicht unterstützt: " + json.path("basis")
                    + " (erwartet " + Ereignis.VERSION + ")");
        }
        String typ = json.path("typ").asText("");
        if (!TYPEN.contains(typ)) {
            throw new EreignisFehler("Unbekannter Ereignistyp: '" + typ + "'");
        }
        if (typ.equals("schritt") && (json.path("name").asText("").isBlank() || json.path("status").asText("").isBlank())) {
            throw new EreignisFehler("Schritt-Ereignis braucht 'name' und 'status'");
        }
        if (typ.equals("undo-ergebnis")
                && (!json.path("nr").isInt() || !UNDO_ERGEBNISSE.contains(json.path("status").asText("")))) {
            throw new EreignisFehler("Undo-Ergebnis braucht 'nr' und Status zurueckgebaut, uebersprungen oder fehlgeschlagen");
        }
        if (typ.equals("ergebnis")) {
            pruefeErgebnis(json);
        }
        if (typ.equals("ende")) {
            String status = json.path("status").asText("");
            if (!status.equals("bestanden") && !status.equals("fehlgeschlagen")) {
                throw new EreignisFehler("Ende-Ereignis braucht Status 'bestanden' oder 'fehlgeschlagen'");
            }
            if (status.equals("fehlgeschlagen")) {
                try {
                    Fehlerklasse.von(json.path("fehler").path("klasse").asText(""));
                } catch (IllegalArgumentException e) {
                    throw new EreignisFehler("Ende-Ereignis braucht fehler.klasse (assertion, umgebung, tool)");
                }
            }
        }
        return new Ereignis(json.get("typ").asText(), json);
    }

    private static void pruefeErgebnis(JsonNode json) {
        if (!ERGEBNIS_ARTEN.contains(json.path("art").asText(""))) {
            throw new EreignisFehler("Ergebnis-Ereignis braucht 'art' (id, login, link)");
        }
        for (String feld : List.of("name", "wert")) {
            if (!json.path(feld).isTextual() || json.path(feld).asText().isBlank()) {
                throw new EreignisFehler("Ergebnis-Ereignis braucht '" + feld + "' als nicht leeren Text");
            }
        }
        for (String feld : List.of("name", "wert")) {
            if (json.path(feld).asText().length() > MAX_ERGEBNIS_TEXT) {
                throw new EreignisFehler("Ergebnis-Ereignis: '" + feld + "' ist länger als " + MAX_ERGEBNIS_TEXT
                        + " Zeichen");
            }
        }
        if (json.path("art").asText().equals("link") && !HTTP_LINK.matcher(json.path("wert").asText()).find()) {
            throw new EreignisFehler("Ergebnis-Ereignis: ein Link muss mit http:// oder https:// beginnen");
        }
    }

    /**
     * Leitet das Ergebnis aus dem Ende-Ereignis der Runtime und dem Prozessausgang ab. Das Ende-Ereignis zählt nur,
     * wenn der Prozess dazu passt, sonst liegt ein Fehler im Tool.
     *
     * @param ende Ende-Ereignis oder {@code null}
     * @param exitCode Exit-Code oder {@code null}, wenn der Prozess abgebrochen wurde
     */
    public static Ergebnis abschliessen(Ereignis ende, Integer exitCode, boolean zeitlimit, String protokollfehler) {
        if (zeitlimit) {
            return new Ergebnis(LaufStatus.FEHLGESCHLAGEN, Fehlerklasse.UMGEBUNG, "Zeitlimit überschritten");
        }
        if (protokollfehler != null) {
            return new Ergebnis(LaufStatus.FEHLGESCHLAGEN, Fehlerklasse.TOOL,
                    "Schnittstelle zur Runtime verletzt: " + protokollfehler);
        }
        if (ende == null) {
            String meldung = exitCode != null && exitCode != 0
                    ? "Testprozess ohne Ergebnis beendet (Exit-Code " + exitCode + ")"
                    : "Testprozess hat kein Ergebnis gemeldet";
            return new Ergebnis(LaufStatus.FEHLGESCHLAGEN, Fehlerklasse.TOOL, meldung);
        }
        boolean bestanden = ende.text("status").equals("bestanden");
        if (bestanden) {
            if (exitCode != null && exitCode != 0) {
                return new Ergebnis(LaufStatus.FEHLGESCHLAGEN, Fehlerklasse.TOOL,
                        "Lauf als bestanden gemeldet, Prozess endete mit Exit-Code " + exitCode);
            }
            return new Ergebnis(LaufStatus.BESTANDEN, null, null);
        }
        JsonNode fehler = ende.json().path("fehler");
        return new Ergebnis(LaufStatus.FEHLGESCHLAGEN, Fehlerklasse.von(fehler.path("klasse").asText()),
                fehler.path("nachricht").asText(""));
    }
}
