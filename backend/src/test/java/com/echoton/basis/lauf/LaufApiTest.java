package com.echoton.basis.lauf;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

/** API-Seam-Test für Läufe: Der Kindprozess ist {@code fake-runner.mjs}, der das "Spec" des Szenarios abspielt. */
@QuarkusTest
class LaufApiTest {

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "geheim-basic");
    }

    private static String starten(String scenarioId) {
        return auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"" + scenarioId + "\",\"name\":\"Maria\"}")
                .post("/api/runs").then().statusCode(202).extract().path("id");
    }

    private static Response abwarten(String id) {
        Instant frist = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(frist)) {
            Response r = auth().get("/api/runs/" + id);
            String status = r.path("run.status");
            if (status.equals("passed") || status.equals("failed")) {
                return r;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("Lauf " + id + " wurde nicht rechtzeitig fertig");
    }

    private static String ereignisse(String id) {
        return auth().accept("text/event-stream").get("/api/runs/" + id + "/events").then().statusCode(200)
                .extract().asString();
    }

    @Test
    void laeufeVerlangenZugang() {
        given().contentType(ContentType.JSON).body("{\"scenarioId\":\"antrag-anlegen\"}")
                .post("/api/runs").then().statusCode(401);
        given().get("/api/runs/x").then().statusCode(401);
    }

    @Test
    void unbekanntesSzenarioUndFehlendeIdWerdenAbgelehnt() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"gibt-es-nicht\"}")
                .post("/api/runs").then().statusCode(404);
        auth().contentType(ContentType.JSON).body("{}").post("/api/runs").then().statusCode(400);
        auth().get("/api/runs/gibt-es-nicht").then().statusCode(404);
    }

    @Test
    void szenarioOhneCodeKannNichtGestartetWerden() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"ohne-code\"}")
                .post("/api/runs").then().statusCode(409);
    }

    @Test
    void bestandenerLaufLiefertSchritteUndStatus() {
        String id = starten("antrag-anlegen");

        Response r = abwarten(id);

        r.then().body("run.status", equalTo("passed"))
                .body("run.scenarioId", equalTo("antrag-anlegen"))
                .body("run.packageVersion", equalTo("1.2.3"))
                .body("run.name", equalTo("Maria"))
                .body("run.errorClass", nullValue())
                .body("run.finishedAt", notNullValue())
                .body("steps.name", hasItem("Antrag anlegen"))
                .body("steps.status", equalTo(java.util.List.of("started", "ok")));
    }

    @Test
    void historieZeigtNameVersionenUndErgebnisNeuesteZuerst() {
        String erster = starten("antrag-anlegen");
        abwarten(erster);
        String zweiter = auth().contentType(ContentType.JSON)
                .body("{\"scenarioId\":\"antrag-genehmigen\",\"name\":\"  \"}")
                .post("/api/runs").then().statusCode(202).extract().path("id");
        abwarten(zweiter);

        var historie = auth().get("/api/runs/history").then().statusCode(200)
                .body("[0].id", equalTo(zweiter))
                .body("[0].name", nullValue())
                .body("[0].status", equalTo("failed"))
                .body("[0].scenarioVersion", org.hamcrest.Matchers.matchesPattern("[0-9a-f]{12}"))
                .body("[0].packageVersion", equalTo("1.2.3"))
                .body("[1].id", equalTo(erster))
                .body("[1].name", equalTo("Maria"))
                .body("[1].finishedAt", notNullValue())
                .extract().response();
        assertTrue(!historie.path("[0].scenarioVersion").equals(historie.path("[1].scenarioVersion")));
    }

    @Test
    void zuLangerNameWirdAbgelehnt() {
        auth().contentType(ContentType.JSON)
                .body("{\"scenarioId\":\"antrag-anlegen\",\"name\":\"" + "x".repeat(101) + "\"}")
                .post("/api/runs").then().statusCode(400);
    }

    @Test
    void historieBegrenztDieAnzahlUndVerlangtZugang() {
        auth().get("/api/runs/history?limit=1").then().statusCode(200).body("$", hasSize(1));
        auth().get("/api/runs/history?limit=-5").then().statusCode(200).body("$", hasSize(1));
        given().get("/api/runs/history").then().statusCode(401);
    }

    @Test
    void assertionFehlerWirdMitFehlerklasseGespeichert() {
        Response r = abwarten(starten("antrag-genehmigen"));

        r.then().body("run.status", equalTo("failed"))
                .body("run.errorClass", equalTo("assertion"))
                .body("run.errorMessage", equalTo("Status weicht ab"));
    }

    @Test
    void abgestuerzterProzessIstToolFehler() {
        abwarten(starten("absturz")).then()
                .body("run.status", equalTo("failed"))
                .body("run.errorClass", equalTo("tool"))
                .body("run.errorMessage", containsString("Exit-Code 3"));
    }

    @Test
    void zeitlimitBeendetDenLaufAlsUmgebungsfehler() {
        abwarten(starten("haengt")).then()
                .body("run.errorClass", equalTo("environment"))
                .body("run.errorMessage", equalTo("Zeitlimit überschritten"));
    }

    @Test
    void verletzteSchnittstellenVersionIstToolFehler() {
        abwarten(starten("protokoll")).then()
                .body("run.errorClass", equalTo("tool"))
                .body("run.errorMessage", containsString("Version"));
    }

    @Test
    void sseLiefertStatusUndSchritteBisZumEnde() {
        String id = starten("antrag-anlegen");

        String sse = ereignisse(id);

        assertTrue(sse.contains("event:step") || sse.contains("event: step"), sse);
        assertTrue(sse.contains("\"status\":\"waiting\""), sse);
        assertTrue(sse.contains("\"status\":\"running\""), sse);
        assertTrue(sse.contains("\"name\":\"Antrag anlegen\""), sse);
        assertTrue(sse.contains("freie Ausgabe des Szenarios"), sse);
        assertTrue(sse.contains("Warnung auf stderr"), sse);
        assertTrue(sse.indexOf("\"status\":\"running\"") < sse.indexOf("\"status\":\"passed\""), sse);
        assertTrue(sse.trim().endsWith("}"), "Der Strom endet mit dem Endstatus: " + sse);
        assertTrue(sse.lastIndexOf("\"status\":\"passed\"") > sse.lastIndexOf("\"name\":\"Antrag anlegen\""), sse);
    }

    @Test
    void sseEinesBeendetenLaufsWirdKomplettWiedergegeben() {
        String id = starten("antrag-genehmigen");
        abwarten(id);

        String sse = ereignisse(id);

        assertTrue(sse.contains("\"status\":\"failed\""), sse);
        assertTrue(sse.contains("\"errorClass\":\"assertion\""), sse);
    }

    @Test
    void letzterLaufJeSzenarioWirdGeliefert() {
        starten("antrag-genehmigen");
        String neuester = starten("antrag-genehmigen");
        abwarten(neuester);

        var antwort = auth().get("/api/runs/latest").then().statusCode(200).extract().response();

        java.util.List<java.util.Map<String, Object>> laeufe = antwort.path("findAll { it.scenarioId == 'antrag-genehmigen' }");
        assertEquals(1, laeufe.size());
        assertEquals(neuester, laeufe.get(0).get("id"));
        assertEquals("failed", laeufe.get(0).get("status"));
        given().get("/api/runs/latest").then().statusCode(401);
    }

    @Test
    void sseFuerUnbekanntenLaufIst404() {
        auth().accept("text/event-stream").get("/api/runs/gibt-es-nicht/events").then().statusCode(404);
    }

    @Test
    void nurEinLaufZugleichWeitereWartenInDerReihenfolge() {
        String erster = starten("langsam");
        String zweiter = starten("antrag-anlegen");

        assertEquals("waiting", auth().get("/api/runs/" + zweiter).path("run.status"));
        Response ersterErgebnis = abwarten(erster);
        Response zweiterErgebnis = abwarten(zweiter);

        Instant ersterEnde = Instant.parse(ersterErgebnis.path("run.finishedAt"));
        Instant zweiterStart = Instant.parse(zweiterErgebnis.path("run.startedAt"));
        assertTrue(!zweiterStart.isBefore(ersterEnde), "Zweiter Lauf startete vor dem Ende des ersten");
    }

    private static void aufStatus(String id, String status) {
        Instant frist = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(frist)) {
            Response r = auth().get("/api/runs/" + id);
            // "running" gilt erst, wenn der Kindprozess seinen ersten Schritt gemeldet hat
            if (status.equals(r.path("run.status"))
                    && (!status.equals("running") || !r.<java.util.List<?>>path("steps").isEmpty())) {
                return;
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("Lauf " + id + " erreichte nie den Status " + status);
    }

    @Test
    void warteschlangeZeigtAktuellenLaufUndWartende() {
        String erster = starten("haengt");
        aufStatus(erster, "running");
        String zweiter = starten("antrag-anlegen");
        String dritter = starten("antrag-genehmigen");

        auth().get("/api/runs/queue").then().statusCode(200)
                .body("current.id", equalTo(erster))
                .body("waiting.id", equalTo(java.util.List.of(zweiter, dritter)))
                .body("waiting.status", equalTo(java.util.List.of("waiting", "waiting")));
        given().get("/api/runs/queue").then().statusCode(401);

        auth().post("/api/runs/" + erster + "/abort").then().statusCode(202);
        abwarten(dritter);
        auth().get("/api/runs/queue").then().body("current", nullValue()).body("waiting", hasSize(0));
    }

    @Test
    void abbruchBeendetDenLaufendenLaufMitErhaltenemProtokoll() {
        String id = starten("haengt");
        aufStatus(id, "running");

        auth().post("/api/runs/" + id + "/abort").then().statusCode(202);

        Response r = abwarten(id);
        r.then().body("run.status", equalTo("failed"))
                .body("run.errorMessage", equalTo("Vom Nutzer abgebrochen"))
                .body("run.errorClass", equalTo("abort"))
                .body("run.startedAt", notNullValue())
                .body("steps.name", hasItem("Hängt"));
        String sse = ereignisse(id);
        assertTrue(sse.contains("\"status\":\"waiting\"") && sse.contains("\"status\":\"running\""), sse);
        assertTrue(sse.contains("Vom Nutzer abgebrochen"), sse);
        assertTrue(sse.contains("\"errorClass\":\"abort\""), sse);
    }

    @Test
    void abbruchEinesWartendenLaufsStartetIhnNie() {
        String erster = starten("haengt");
        aufStatus(erster, "running");
        String zweiter = starten("antrag-anlegen");

        auth().post("/api/runs/" + zweiter + "/abort").then().statusCode(202);

        auth().get("/api/runs/" + zweiter).then().body("run.status", equalTo("failed"))
                .body("run.errorMessage", equalTo("Vom Nutzer abgebrochen"))
                .body("run.errorClass", equalTo("abort"))
                .body("run.startedAt", nullValue());
        auth().get("/api/runs/queue").then().body("waiting", hasSize(0));
        auth().post("/api/runs/" + erster + "/abort").then().statusCode(202);
        abwarten(erster);
        auth().get("/api/runs/" + zweiter).then().body("run.status", equalTo("failed"))
                .body("run.startedAt", nullValue());
    }

    @Test
    void abbruchLoestKeinUndoAus() {
        String id = starten("haengt");
        aufStatus(id, "running");
        auth().post("/api/runs/" + id + "/abort").then().statusCode(202);
        abwarten(id);

        String sse = ereignisse(id);

        assertTrue(!sse.contains("undo"), sse);
        assertTrue(sse.lastIndexOf("event:status") > sse.lastIndexOf("event:step")
                || sse.lastIndexOf("event: status") > sse.lastIndexOf("event: step"), sse);
    }

    @Test
    void abbruchBeendeterOderUnbekannterLaeufeWirdAbgelehnt() {
        String id = starten("antrag-anlegen");
        abwarten(id);

        auth().post("/api/runs/" + id + "/abort").then().statusCode(409);
        auth().post("/api/runs/gibt-es-nicht/abort").then().statusCode(404);
        given().post("/api/runs/" + id + "/abort").then().statusCode(401);
    }

    @Test
    void kindprozessBekommtLaufUmgebungOhneBackendSecrets() {
        String id = starten("umgebung");
        abwarten(id);

        String sse = ereignisse(id);

        assertTrue(sse.contains("BASIS_RUN_ID=" + id), sse);
        assertTrue(sse.contains("BASIS_APP_URL=https://app.test.example/portal"), sse);
        assertTrue(sse.contains("BASIS_AUTH_PASSWORD=-"), sse);
        assertTrue(sse.contains("BASIS_ARTIFACTS=on"), sse);
    }

    @Test
    void sessionsVerzeichnisIstNurFuerDenContainerBenutzerLesbar() throws Exception {
        String id = starten("umgebung");
        abwarten(id);

        Path sessions = Path.of(ConfigProvider.getConfig().getValue("basis.data.path", String.class), "sessions");

        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(sessions)));
    }

    @Test
    void loopbackNimmtNurDasTokenDesLaufendenLaufsAn() {
        String id = starten("loopback");

        Response r = abwarten(id);

        r.then().body("run.status", equalTo("passed"))
                .body("steps.name", hasItem("Über Loopback"));
        // Nach dem Lauf ist das Token ungültig.
        given().contentType(ContentType.JSON)
                .header("Authorization", "Bearer irgendwas")
                .body("{\"basis\":1,\"type\":\"step\",\"name\":\"x\",\"status\":\"ok\"}")
                .post("/internal/runs/" + id + "/events").then().statusCode(401);
    }

    @Test
    void undoEintraegeStehenImProtokollUndImLiveStrom() {
        String id = starten("undo");

        abwarten(id).then().body("run.status", equalTo("passed"));

        auth().get("/api/runs/" + id + "/run-log").then().statusCode(200)
                .body("size()", equalTo(2))
                .body("[0].nr", equalTo(1))
                .body("[0].objectType", equalTo("antrag"))
                .body("[0].id", equalTo("4711"))
                .body("[0].handler", equalTo("undo/antrag.ts"))
                .body("[0].params.antragId", equalTo("4711"))
                .body("[1].objectType", equalTo("dokument"))
                .body("[1].params.size()", equalTo(0));
        String sse = ereignisse(id);
        assertTrue(sse.contains("event:undo") || sse.contains("event: undo"), sse);
        assertTrue(sse.contains("\"handler\":\"undo/dokument.ts\""), sse);
        given().get("/api/runs/" + id + "/run-log").then().statusCode(401);
        auth().get("/api/runs/gibt-es-nicht/run-log").then().statusCode(404);
    }

    private static String starten(String scenarioId, boolean datenModus) {
        return auth().contentType(ContentType.JSON)
                .body("{\"scenarioId\":\"" + scenarioId + "\",\"dataMode\":" + datenModus + "}")
                .post("/api/runs").then().statusCode(202).extract().path("id");
    }

    @Test
    void imDatenModusEndetDerLaufAnDataReadyUndMeldetDieErgebnisse() {
        String id = starten("daten", true);

        abwarten(id).then()
                .body("run.status", equalTo("passed"))
                .body("run.dataMode", equalTo(true))
                .body("steps.name", contains("Daten anlegen"))
                .body("results.size()", equalTo(3))
                .body("results[0].kind", equalTo("id"))
                .body("results[0].name", equalTo("Antrag"))
                .body("results[0].value", equalTo("4711"))
                .body("results[1].kind", equalTo("login"))
                .body("results[2].kind", equalTo("link"))
                .body("results[2].value", equalTo("https://app.example/antraege/4711"));
        String sse = ereignisse(id);
        assertTrue(sse.contains("event:result") || sse.contains("event: result"), sse);
        assertTrue(sse.contains("BASIS_DATA_MODE=1"), sse);
        assertTrue(!sse.contains("Antrag einreichen"), sse);
    }

    @Test
    void imNormalenModusLaeuftDasSzenarioWeiter() {
        String id = starten("daten");

        abwarten(id).then()
                .body("run.status", equalTo("passed"))
                .body("run.dataMode", equalTo(false))
                .body("steps.name", contains("Daten anlegen", "Antrag einreichen"))
                .body("results.size()", equalTo(3));
        assertTrue(ereignisse(id).contains("BASIS_DATA_MODE=-"));
    }

    @Test
    void datenModusFalseImManifestLehntDenDatenModusAb() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"ohne-daten-modus\",\"dataMode\":true}")
                .post("/api/runs").then().statusCode(400);
        String id = starten("ohne-daten-modus");
        abwarten(id).then().body("run.status", equalTo("passed")).body("run.dataMode", equalTo(false));
    }

    @Test
    void szenarienMeldenDenDatenModus() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("find { it.id == 'daten' }.dataMode", equalTo(true))
                .body("find { it.id == 'ohne-daten-modus' }.dataMode", equalTo(false));
    }

    @Test
    void undoEndpunktVerlangtTokenUndBegrenztDenBody() {
        String id = starten("langsam");
        String body = "{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\"}";
        given().contentType(ContentType.JSON).body(body).post("/internal/runs/" + id + "/undo").then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Bearer x").body(body)
                .post("/internal/runs/" + id + "/undo").then().statusCode(401);
        abwarten(id);
        assertEquals(0, ((java.util.List<?>) auth().get("/api/runs/" + id + "/run-log").path("$")).size());

        String gross = "{\"basis\":1,\"objectType\":\"t\",\"id\":\"1\",\"handler\":\"h\",\"params\":{\"x\":\""
                + "x".repeat(1_200_000) + "\"}}";
        // Der Server weist den Body vor dem Lesen ab und trennt, der Client sieht je nach Timing 413 oder einen Abbruch.
        try {
            given().contentType(ContentType.JSON).body(gross).post("/internal/runs/" + id + "/undo").then()
                    .statusCode(413);
        } catch (Exception e) {
            assertTrue(e instanceof java.net.SocketException || e.getCause() instanceof java.net.SocketException, e.toString());
        }
    }

    @Test
    void loopbackOhneOderMitUnbekanntemTokenIstAbgelehnt() {
        String body = "{\"basis\":1,\"type\":\"start\"}";
        given().contentType(ContentType.JSON).body(body).post("/internal/runs/unbekannt/events")
                .then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Bearer x").body(body)
                .post("/internal/runs/unbekannt/events").then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Basic dGVzdGVyOmdlaGVpbS1iYXNpYw==")
                .body(body).post("/internal/runs/unbekannt/events").then().statusCode(401);
    }

    @Test
    void unterInternLiegenNurTokenGeschuetzteLoopbackEndpunkte() {
        String body = "{\"basis\":1,\"type\":\"start\"}";
        for (String pfad : new String[] {"/internal/runs/x/events", "/internal/runs/x/undo"}) {
            given().contentType(ContentType.JSON).body(body).post(pfad).then().statusCode(401);
        }
        for (String pfad : new String[] {"/internal", "/internal/runs/x", "/internal/runs/x/events",
                "/internal/runs/x/undo", "/internal/status", "/internal/config"}) {
            int status = given().get(pfad).then().extract().statusCode();
            assertTrue(status == 404 || status == 405, pfad + " lieferte " + status);
        }
    }

    @Test
    void personasDesManifestsGehenAnDieRuntime() {
        String id = starten("umgebung");
        abwarten(id);

        assertTrue(ereignisse(id).contains("BASIS_PERSONAS_DECLARED=[\\\"antragsteller\\\"]"), ereignisse(id));
    }

    @Test
    void ereignisstromIstNichtOeffentlichUndHealthBleibtOffen() {
        given().get("/q/health").then().statusCode(200);
        given().get("/api/runs/x/events").then().statusCode(401);
    }
}
