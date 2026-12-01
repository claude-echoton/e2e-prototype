package com.echoton.basis.lauf;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * API-Seam-Test für Undo-Läufe. Der Kindprozess ist {@code fake-runner.mjs}: Im Undo-Modus meldet er je Eintrag das
 * Ergebnis nach {@code params.verhalten}. Die Läufe mit Protokoll legen die Tests direkt in SQLite an. Das entspricht dem
 * Zustand nach einem Neustart, denn der Undo liest nur die Datenbank.
 */
@QuarkusTest
class UndoApiTest {

    @Inject
    LaufRepository laeufe;
    @Inject
    ProtokollRepository protokoll;
    @Inject
    LaufOrchestrator orchestrator;
    @Inject
    ObjectMapper json;

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "geheim-basic");
    }

    private static Response abwarten(String id) {
        Instant frist = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(frist)) {
            Response r = auth().get("/api/laeufe/" + id);
            String status = r.path("lauf.status");
            if (status.equals("bestanden") || status.equals("fehlgeschlagen")) {
                return r;
            }
            pause();
        }
        throw new AssertionError("Lauf " + id + " wurde nicht rechtzeitig fertig");
    }

    private static void aufLaeuft(String id) {
        Instant frist = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(frist)) {
            if ("laeuft".equals(auth().get("/api/laeufe/" + id).path("lauf.status"))) {
                return;
            }
            pause();
        }
        throw new AssertionError("Lauf " + id + " erreichte nie den Status laeuft");
    }

    private static void pause() {
        try {
            Thread.sleep(25);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String ereignisse(String id) {
        return auth().accept("text/event-stream").get("/api/laeufe/" + id + "/ereignisse").then().statusCode(200)
                .extract().asString();
    }

    /** Ein beendeter Lauf mit Protokoll, ein Eintrag je Verhalten des fake-runners. */
    private String beendeterLauf(LaufStatus status, String... verhalten) {
        String id = UUID.randomUUID().toString();
        laeufe.anlegen(new Lauf(id, "antrag-anlegen", "abc", "1.2.3", null, false, LaufStatus.WARTEND, null, null, Instant.now(),
                null, null));
        for (int i = 0; i < verhalten.length; i++) {
            protokoll.anhaengen(id, "antrag", "A" + (i + 1), "undo/antrag.ts",
                    json.createObjectNode().put("verhalten", verhalten[i]), Instant.now());
        }
        laeufe.abschliessen(id, status, null, status == LaufStatus.BESTANDEN ? null : "Vom Nutzer abgebrochen",
                Instant.now());
        return id;
    }

    private static String undoStarten(String id) {
        return auth().post("/api/laeufe/" + id + "/undo").then().statusCode(202)
                .header("Location", containsString("/api/laeufe/")).body("modus", equalTo("undo"))
                .body("undoVon", equalTo(id)).extract().path("id");
    }

    @Test
    void undoVerlangtZugang() {
        given().post("/api/laeufe/x/undo").then().statusCode(401);
        given().post("/api/laeufe/x/undo/verwerfen").then().statusCode(401);
        given().get("/api/laeufe/offene-undo").then().statusCode(401);
    }

    @Test
    void undoBautObjekteInUmgekehrterReihenfolgeZurueckUndMeldetDasErgebnisJeObjekt() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok", "abweichend", "ok");

        String undo = undoStarten(id);
        Response r = abwarten(undo);

        r.then().body("lauf.status", equalTo("bestanden")).body("lauf.modus", equalTo("undo"))
                .body("lauf.szenarioId", equalTo("antrag-anlegen"));
        auth().get("/api/laeufe/" + id + "/protokoll").then()
                .body("status", equalTo(List.of("zurueckgebaut", "uebersprungen", "zurueckgebaut")))
                .body("[1].meldung", equalTo("abweichend"))
                .body("[0].meldung", nullValue());
        String sse = ereignisse(undo);
        assertTrue(sse.contains("event:undo-ergebnis") || sse.contains("event: undo-ergebnis"), sse);
        assertTrue(sse.indexOf("\"nr\":3") < sse.indexOf("\"nr\":2") && sse.indexOf("\"nr\":2") < sse.indexOf("\"nr\":1"),
                sse);
        auth().get("/api/laeufe/offene-undo").then().body("lauf.id", not(hasItem(id)));
    }

    @Test
    void fehlgeschlagenerGegenschrittLaesstDenEintragOffenUndMachtDenUndoLaufFehlgeschlagen() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok", "fehler");

        Response r = abwarten(undoStarten(id));

        r.then().body("lauf.status", equalTo("fehlgeschlagen")).body("lauf.fehlerklasse", equalTo("assertion"));
        auth().get("/api/laeufe/" + id + "/protokoll").then()
                .body("status", equalTo(List.of("zurueckgebaut", "fehlgeschlagen")));
        auth().get("/api/laeufe/offene-undo").then().body("find { it.lauf.id == '" + id + "' }.offen", equalTo(1));

        // Ein zweiter Undo wiederholt nur den fehlgeschlagenen Eintrag
        String wiederholung = undoStarten(id);
        abwarten(wiederholung);
        String sse = ereignisse(wiederholung);
        assertTrue(sse.contains("\"nr\":2") && !sse.contains("\"nr\":1,"), sse);
    }

    @Test
    void undoFunktioniertFuerAbgebrochenenLaufOhneAutomatismus() {
        String id = beendeterLauf(LaufStatus.FEHLGESCHLAGEN, "ok");

        // Kein automatisches Undo: Der Eintrag bleibt offen und erscheint als Hinweis
        auth().get("/api/laeufe/" + id + "/protokoll").then().body("[0].status", equalTo("offen"));
        auth().get("/api/laeufe/offene-undo").then().statusCode(200)
                .body("find { it.lauf.id == '" + id + "' }.offen", equalTo(1))
                .body("find { it.lauf.id == '" + id + "' }.lauf.status", equalTo("fehlgeschlagen"));

        abwarten(undoStarten(id)).then().body("lauf.status", equalTo("bestanden"));

        auth().get("/api/laeufe/" + id + "/protokoll").then().body("[0].status", equalTo("zurueckgebaut"));
    }

    @Test
    void undoEinesUnterbrochenenLaufsNachNeustartDesBackends() {
        String id = UUID.randomUUID().toString();
        laeufe.anlegen(new Lauf(id, "antrag-anlegen", "abc", "1.2.3", null, false, LaufStatus.WARTEND, null, null, Instant.now(),
                null, null));
        laeufe.alsLaufendMarkieren(id, Instant.now());
        protokoll.anhaengen(id, "antrag", "A1", "undo/antrag.ts", json.createObjectNode(), Instant.now());

        // Der Start des Backends schließt unterbrochene Läufe ab, der Undo liest danach nur noch SQLite
        orchestrator.beimStart(null);

        auth().get("/api/laeufe/" + id).then().body("lauf.status", equalTo("fehlgeschlagen"));
        abwarten(undoStarten(id)).then().body("lauf.status", equalTo("bestanden"));
        auth().get("/api/laeufe/" + id + "/protokoll").then().body("[0].status", equalTo("zurueckgebaut"));
    }

    @Test
    void undoNachEinemEchtenLaufMitRegistrierungenUeberDieRuntime() {
        String id = auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"undo\"}").post("/api/laeufe")
                .then().statusCode(202).extract().path("id");
        abwarten(id).then().body("lauf.status", equalTo("bestanden"));
        auth().get("/api/laeufe/offene-undo").then().body("find { it.lauf.id == '" + id + "' }.offen", equalTo(2));

        abwarten(undoStarten(id)).then().body("lauf.status", equalTo("bestanden"));

        auth().get("/api/laeufe/" + id + "/protokoll").then()
                .body("status", equalTo(List.of("zurueckgebaut", "zurueckgebaut")));
    }

    @Test
    void undoWirdAbgelehntWennLaufUnbekanntNochLaufendOderOhneOffeneEintraege() {
        auth().post("/api/laeufe/gibt-es-nicht/undo").then().statusCode(404);

        String laufend = auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"haengt\"}").post("/api/laeufe")
                .then().statusCode(202).extract().path("id");
        aufLaeuft(laufend);
        auth().post("/api/laeufe/" + laufend + "/undo").then().statusCode(409);
        auth().post("/api/laeufe/" + laufend + "/abbruch").then().statusCode(202);
        abwarten(laufend);
        // Beendet, aber ohne Protokoll
        auth().post("/api/laeufe/" + laufend + "/undo").then().statusCode(409);

        String erledigt = beendeterLauf(LaufStatus.BESTANDEN, "ok");
        abwarten(undoStarten(erledigt));
        auth().post("/api/laeufe/" + erledigt + "/undo").then().statusCode(409);
    }

    @Test
    void einUndoLaufLaesstSichNichtErneutZurueckbauen() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok");
        String undo = undoStarten(id);
        abwarten(undo);

        auth().post("/api/laeufe/" + undo + "/undo").then().statusCode(409);
        auth().post("/api/laeufe/" + undo + "/undo/verwerfen").then().statusCode(409);
    }

    @Test
    void zweiterUndoWaehrendDerErsteLaeuftIstEinKonflikt() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "haengt");
        String undo = undoStarten(id);
        aufLaeuft(undo);

        auth().post("/api/laeufe/" + id + "/undo").then().statusCode(409);
        auth().post("/api/laeufe/" + id + "/undo/verwerfen").then().statusCode(409);
        auth().get("/api/laeufe/warteschlange").then().body("aktuell.id", equalTo(undo))
                .body("aktuell.modus", equalTo("undo"));

        // Abgebrochener Undo: Der Eintrag bleibt offen und der Undo lässt sich erneut starten
        auth().post("/api/laeufe/" + undo + "/abbruch").then().statusCode(202);
        abwarten(undo).then().body("lauf.fehlermeldung", equalTo("Vom Nutzer abgebrochen"));
        auth().get("/api/laeufe/" + id + "/protokoll").then().body("[0].status", equalTo("offen"));
        auth().post("/api/laeufe/" + id + "/undo/verwerfen").then().statusCode(200).body("verworfen", equalTo(1));
    }

    @Test
    void offeneEintraegeLassenSichBewusstVerwerfen() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok", "ok");
        auth().get("/api/laeufe/offene-undo").then().body("find { it.lauf.id == '" + id + "' }.offen", equalTo(2));

        auth().post("/api/laeufe/" + id + "/undo/verwerfen").then().statusCode(200).body("verworfen", equalTo(2));

        auth().get("/api/laeufe/" + id + "/protokoll").then()
                .body("status", equalTo(List.of("verworfen", "verworfen")));
        auth().get("/api/laeufe/offene-undo").then().body("lauf.id", not(hasItem(id)));
        auth().post("/api/laeufe/" + id + "/undo").then().statusCode(409);
        auth().post("/api/laeufe/" + id + "/undo/verwerfen").then().statusCode(409);
        auth().post("/api/laeufe/gibt-es-nicht/undo/verwerfen").then().statusCode(404);
    }

    @Test
    void verwerfenEinesLaufendenLaufsIstEinKonflikt() {
        String laufend = auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"haengt\"}").post("/api/laeufe")
                .then().statusCode(202).extract().path("id");
        aufLaeuft(laufend);

        auth().post("/api/laeufe/" + laufend + "/undo/verwerfen").then().statusCode(409);

        auth().post("/api/laeufe/" + laufend + "/abbruch").then().statusCode(202);
        abwarten(laufend);
    }

    @Test
    void undoLaeufeErscheinenNichtAlsLetzterLaufDesSzenarios() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok");
        String undo = undoStarten(id);
        abwarten(undo);

        var letzte = auth().get("/api/laeufe/letzte").then().statusCode(200).extract().response();

        List<String> ids = letzte.path("id");
        assertTrue(!ids.contains(undo), "Der Undo-Lauf darf den Lauf des Szenarios nicht verdrängen");
        letzte.then().body("modus", not(hasItem("undo")));
    }

    @Test
    void ergebnisseNimmtNurEinUndoLaufFuerOffeneEintraegeAn() {
        String normal = beendeterLauf(LaufStatus.BESTANDEN, "ok");
        Ereignis ergebnis = EreignisAuswertung.lesenStreng(
                "{\"basis\":1,\"typ\":\"undo-ergebnis\",\"nr\":1,\"status\":\"zurueckgebaut\"}");
        assertThrows(EreignisFehler.class, () -> orchestrator.ereignisAnnehmen(normal, ergebnis));

        String undo = UUID.randomUUID().toString();
        laeufe.anlegen(new Lauf(undo, "antrag-anlegen", "abc", "1.2.3", null, false, LaufStatus.WARTEND, null, null, Instant.now(),
                null, null, LaufModus.UNDO, normal));
        orchestrator.ereignisAnnehmen(undo, ergebnis);
        assertEquals(UndoStatus.ZURUECKGEBAUT, protokoll.laden(normal).get(0).status());
        // Ein Eintrag lässt sich nicht zweimal erledigen und unbekannte Einträge gibt es nicht
        assertThrows(EreignisFehler.class, () -> orchestrator.ereignisAnnehmen(undo, ergebnis));
        Ereignis unbekannt = EreignisAuswertung.lesenStreng(
                "{\"basis\":1,\"typ\":\"undo-ergebnis\",\"nr\":9,\"status\":\"zurueckgebaut\"}");
        assertThrows(EreignisFehler.class, () -> orchestrator.ereignisAnnehmen(undo, unbekannt));
    }

    @Test
    void undoLaufOhneOffeneEintraegeBeimStartIstBestanden() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "haengt");
        String undo = undoStarten(id);
        aufLaeuft(undo);
        auth().post("/api/laeufe/" + undo + "/abbruch").then().statusCode(202);
        abwarten(undo);
        protokoll.verwerfen(id, Instant.now());

        // Das Protokoll ist leer, wenn der Undo-Lauf an die Reihe kommt: Er endet ohne Gegenschritt
        Lauf leer = laeufe.laden(id).orElseThrow();
        Lauf lauf = orchestrator.undoStarten(leer).orElseThrow();

        abwarten(lauf.id()).then().body("lauf.status", equalTo("bestanden")).body("lauf.gestartetAm", notNullValue())
                .body("schritte", hasSize(0));
    }
}
