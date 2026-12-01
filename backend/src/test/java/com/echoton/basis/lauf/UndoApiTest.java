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
            Response r = auth().get("/api/runs/" + id);
            String status = r.path("run.status");
            if (status.equals("passed") || status.equals("failed")) {
                return r;
            }
            pause();
        }
        throw new AssertionError("Lauf " + id + " wurde nicht rechtzeitig fertig");
    }

    private static void aufLaeuft(String id) {
        Instant frist = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(frist)) {
            if ("running".equals(auth().get("/api/runs/" + id).path("run.status"))) {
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
        return auth().accept("text/event-stream").get("/api/runs/" + id + "/events").then().statusCode(200)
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
        return auth().post("/api/runs/" + id + "/undo").then().statusCode(202)
                .header("Location", containsString("/api/runs/")).body("mode", equalTo("undo"))
                .body("undoOf", equalTo(id)).extract().path("id");
    }

    @Test
    void undoVerlangtZugang() {
        given().post("/api/runs/x/undo").then().statusCode(401);
        given().post("/api/runs/x/undo/discard").then().statusCode(401);
        given().get("/api/runs/open-undo").then().statusCode(401);
    }

    @Test
    void undoBautObjekteInUmgekehrterReihenfolgeZurueckUndMeldetDasErgebnisJeObjekt() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok", "abweichend", "ok");

        String undo = undoStarten(id);
        Response r = abwarten(undo);

        r.then().body("run.status", equalTo("passed")).body("run.mode", equalTo("undo"))
                .body("run.scenarioId", equalTo("antrag-anlegen"));
        auth().get("/api/runs/" + id + "/run-log").then()
                .body("status", equalTo(List.of("reverted", "skipped", "reverted")))
                .body("[1].message", equalTo("abweichend"))
                .body("[0].message", nullValue());
        String sse = ereignisse(undo);
        assertTrue(sse.contains("event:undo-result") || sse.contains("event: undo-result"), sse);
        assertTrue(sse.indexOf("\"nr\":3") < sse.indexOf("\"nr\":2") && sse.indexOf("\"nr\":2") < sse.indexOf("\"nr\":1"),
                sse);
        auth().get("/api/runs/open-undo").then().body("run.id", not(hasItem(id)));
    }

    @Test
    void fehlgeschlagenerGegenschrittLaesstDenEintragOffenUndMachtDenUndoLaufFehlgeschlagen() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok", "fehler");

        Response r = abwarten(undoStarten(id));

        r.then().body("run.status", equalTo("failed")).body("run.errorClass", equalTo("assertion"));
        auth().get("/api/runs/" + id + "/run-log").then()
                .body("status", equalTo(List.of("reverted", "failed")));
        auth().get("/api/runs/open-undo").then().body("find { it.run.id == '" + id + "' }.open", equalTo(1));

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
        auth().get("/api/runs/" + id + "/run-log").then().body("[0].status", equalTo("open"));
        auth().get("/api/runs/open-undo").then().statusCode(200)
                .body("find { it.run.id == '" + id + "' }.open", equalTo(1))
                .body("find { it.run.id == '" + id + "' }.run.status", equalTo("failed"));

        abwarten(undoStarten(id)).then().body("run.status", equalTo("passed"));

        auth().get("/api/runs/" + id + "/run-log").then().body("[0].status", equalTo("reverted"));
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

        auth().get("/api/runs/" + id).then().body("run.status", equalTo("failed"));
        abwarten(undoStarten(id)).then().body("run.status", equalTo("passed"));
        auth().get("/api/runs/" + id + "/run-log").then().body("[0].status", equalTo("reverted"));
    }

    @Test
    void undoNachEinemEchtenLaufMitRegistrierungenUeberDieRuntime() {
        String id = auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"undo\"}").post("/api/runs")
                .then().statusCode(202).extract().path("id");
        abwarten(id).then().body("run.status", equalTo("passed"));
        auth().get("/api/runs/open-undo").then().body("find { it.run.id == '" + id + "' }.open", equalTo(2));

        abwarten(undoStarten(id)).then().body("run.status", equalTo("passed"));

        auth().get("/api/runs/" + id + "/run-log").then()
                .body("status", equalTo(List.of("reverted", "reverted")));
    }

    @Test
    void undoWirdAbgelehntWennLaufUnbekanntNochLaufendOderOhneOffeneEintraege() {
        auth().post("/api/runs/gibt-es-nicht/undo").then().statusCode(404);

        String laufend = auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"haengt\"}").post("/api/runs")
                .then().statusCode(202).extract().path("id");
        aufLaeuft(laufend);
        auth().post("/api/runs/" + laufend + "/undo").then().statusCode(409);
        auth().post("/api/runs/" + laufend + "/abort").then().statusCode(202);
        abwarten(laufend);
        // Beendet, aber ohne Protokoll
        auth().post("/api/runs/" + laufend + "/undo").then().statusCode(409);

        String erledigt = beendeterLauf(LaufStatus.BESTANDEN, "ok");
        abwarten(undoStarten(erledigt));
        auth().post("/api/runs/" + erledigt + "/undo").then().statusCode(409);
    }

    @Test
    void einUndoLaufLaesstSichNichtErneutZurueckbauen() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok");
        String undo = undoStarten(id);
        abwarten(undo);

        auth().post("/api/runs/" + undo + "/undo").then().statusCode(409);
        auth().post("/api/runs/" + undo + "/undo/discard").then().statusCode(409);
    }

    @Test
    void zweiterUndoWaehrendDerErsteLaeuftIstEinKonflikt() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "haengt");
        String undo = undoStarten(id);
        aufLaeuft(undo);

        auth().post("/api/runs/" + id + "/undo").then().statusCode(409);
        auth().post("/api/runs/" + id + "/undo/discard").then().statusCode(409);
        auth().get("/api/runs/queue").then().body("current.id", equalTo(undo))
                .body("current.mode", equalTo("undo"));

        // Abgebrochener Undo: Der Eintrag bleibt offen und der Undo lässt sich erneut starten
        auth().post("/api/runs/" + undo + "/abort").then().statusCode(202);
        abwarten(undo).then().body("run.errorMessage", equalTo("Vom Nutzer abgebrochen"));
        auth().get("/api/runs/" + id + "/run-log").then().body("[0].status", equalTo("open"));
        auth().post("/api/runs/" + id + "/undo/discard").then().statusCode(200).body("discarded", equalTo(1));
    }

    @Test
    void offeneEintraegeLassenSichBewusstVerwerfen() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok", "ok");
        auth().get("/api/runs/open-undo").then().body("find { it.run.id == '" + id + "' }.open", equalTo(2));

        auth().post("/api/runs/" + id + "/undo/discard").then().statusCode(200).body("discarded", equalTo(2));

        auth().get("/api/runs/" + id + "/run-log").then()
                .body("status", equalTo(List.of("discarded", "discarded")));
        auth().get("/api/runs/open-undo").then().body("run.id", not(hasItem(id)));
        auth().post("/api/runs/" + id + "/undo").then().statusCode(409);
        auth().post("/api/runs/" + id + "/undo/discard").then().statusCode(409);
        auth().post("/api/runs/gibt-es-nicht/undo/discard").then().statusCode(404);
    }

    @Test
    void verwerfenEinesLaufendenLaufsIstEinKonflikt() {
        String laufend = auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"haengt\"}").post("/api/runs")
                .then().statusCode(202).extract().path("id");
        aufLaeuft(laufend);

        auth().post("/api/runs/" + laufend + "/undo/discard").then().statusCode(409);

        auth().post("/api/runs/" + laufend + "/abort").then().statusCode(202);
        abwarten(laufend);
    }

    @Test
    void undoLaeufeErscheinenNichtAlsLetzterLaufDesSzenarios() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "ok");
        String undo = undoStarten(id);
        abwarten(undo);

        var letzte = auth().get("/api/runs/latest").then().statusCode(200).extract().response();

        List<String> ids = letzte.path("id");
        assertTrue(!ids.contains(undo), "Der Undo-Lauf darf den Lauf des Szenarios nicht verdrängen");
        letzte.then().body("mode", not(hasItem("undo")));
    }

    @Test
    void ergebnisseNimmtNurEinUndoLaufFuerOffeneEintraegeAn() {
        String normal = beendeterLauf(LaufStatus.BESTANDEN, "ok");
        Ereignis ergebnis = EreignisAuswertung.lesenStreng(
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":1,\"status\":\"reverted\"}");
        assertThrows(EreignisFehler.class, () -> orchestrator.ereignisAnnehmen(normal, ergebnis));

        String undo = UUID.randomUUID().toString();
        laeufe.anlegen(new Lauf(undo, "antrag-anlegen", "abc", "1.2.3", null, false, LaufStatus.WARTEND, null, null, Instant.now(),
                null, null, LaufModus.UNDO, normal));
        orchestrator.ereignisAnnehmen(undo, ergebnis);
        assertEquals(UndoStatus.ZURUECKGEBAUT, protokoll.laden(normal).get(0).status());
        // Ein Eintrag lässt sich nicht zweimal erledigen und unbekannte Einträge gibt es nicht
        assertThrows(EreignisFehler.class, () -> orchestrator.ereignisAnnehmen(undo, ergebnis));
        Ereignis unbekannt = EreignisAuswertung.lesenStreng(
                "{\"basis\":1,\"type\":\"undo-result\",\"nr\":9,\"status\":\"reverted\"}");
        assertThrows(EreignisFehler.class, () -> orchestrator.ereignisAnnehmen(undo, unbekannt));
    }

    @Test
    void undoLaufOhneOffeneEintraegeBeimStartIstBestanden() {
        String id = beendeterLauf(LaufStatus.BESTANDEN, "haengt");
        String undo = undoStarten(id);
        aufLaeuft(undo);
        auth().post("/api/runs/" + undo + "/abort").then().statusCode(202);
        abwarten(undo);
        protokoll.verwerfen(id, Instant.now());

        // Das Protokoll ist leer, wenn der Undo-Lauf an die Reihe kommt: Er endet ohne Gegenschritt
        Lauf leer = laeufe.laden(id).orElseThrow();
        Lauf lauf = orchestrator.undoStarten(leer).orElseThrow();

        abwarten(lauf.id()).then().body("run.status", equalTo("passed")).body("run.startedAt", notNullValue())
                .body("steps", hasSize(0));
    }
}
