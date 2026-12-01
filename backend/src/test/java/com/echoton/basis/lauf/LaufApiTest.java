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

    private static String starten(String szenarioId) {
        return auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"" + szenarioId + "\",\"name\":\"Maria\"}")
                .post("/api/laeufe").then().statusCode(202).extract().path("id");
    }

    private static Response abwarten(String id) {
        Instant frist = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(frist)) {
            Response r = auth().get("/api/laeufe/" + id);
            String status = r.path("lauf.status");
            if (status.equals("bestanden") || status.equals("fehlgeschlagen")) {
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
        return auth().accept("text/event-stream").get("/api/laeufe/" + id + "/ereignisse").then().statusCode(200)
                .extract().asString();
    }

    @Test
    void laeufeVerlangenZugang() {
        given().contentType(ContentType.JSON).body("{\"szenarioId\":\"antrag-anlegen\"}")
                .post("/api/laeufe").then().statusCode(401);
        given().get("/api/laeufe/x").then().statusCode(401);
    }

    @Test
    void unbekanntesSzenarioUndFehlendeIdWerdenAbgelehnt() {
        auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"gibt-es-nicht\"}")
                .post("/api/laeufe").then().statusCode(404);
        auth().contentType(ContentType.JSON).body("{}").post("/api/laeufe").then().statusCode(400);
        auth().get("/api/laeufe/gibt-es-nicht").then().statusCode(404);
    }

    @Test
    void szenarioOhneCodeKannNichtGestartetWerden() {
        auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"ohne-code\"}")
                .post("/api/laeufe").then().statusCode(409);
    }

    @Test
    void bestandenerLaufLiefertSchritteUndStatus() {
        String id = starten("antrag-anlegen");

        Response r = abwarten(id);

        r.then().body("lauf.status", equalTo("bestanden"))
                .body("lauf.szenarioId", equalTo("antrag-anlegen"))
                .body("lauf.paketVersion", equalTo("1.2.3"))
                .body("lauf.name", equalTo("Maria"))
                .body("lauf.fehlerklasse", nullValue())
                .body("lauf.beendetAm", notNullValue())
                .body("schritte.name", hasItem("Antrag anlegen"))
                .body("schritte.status", equalTo(java.util.List.of("gestartet", "ok")));
    }

    @Test
    void historieZeigtNameVersionenUndErgebnisNeuesteZuerst() {
        String erster = starten("antrag-anlegen");
        abwarten(erster);
        String zweiter = auth().contentType(ContentType.JSON)
                .body("{\"szenarioId\":\"antrag-genehmigen\",\"name\":\"  \"}")
                .post("/api/laeufe").then().statusCode(202).extract().path("id");
        abwarten(zweiter);

        var historie = auth().get("/api/laeufe/historie").then().statusCode(200)
                .body("[0].id", equalTo(zweiter))
                .body("[0].name", nullValue())
                .body("[0].status", equalTo("fehlgeschlagen"))
                .body("[0].szenarioVersion", org.hamcrest.Matchers.matchesPattern("[0-9a-f]{12}"))
                .body("[0].paketVersion", equalTo("1.2.3"))
                .body("[1].id", equalTo(erster))
                .body("[1].name", equalTo("Maria"))
                .body("[1].beendetAm", notNullValue())
                .extract().response();
        assertTrue(!historie.path("[0].szenarioVersion").equals(historie.path("[1].szenarioVersion")));
    }

    @Test
    void zuLangerNameWirdAbgelehnt() {
        auth().contentType(ContentType.JSON)
                .body("{\"szenarioId\":\"antrag-anlegen\",\"name\":\"" + "x".repeat(101) + "\"}")
                .post("/api/laeufe").then().statusCode(400);
    }

    @Test
    void historieBegrenztDieAnzahlUndVerlangtZugang() {
        auth().get("/api/laeufe/historie?limit=1").then().statusCode(200).body("$", hasSize(1));
        auth().get("/api/laeufe/historie?limit=-5").then().statusCode(200).body("$", hasSize(1));
        given().get("/api/laeufe/historie").then().statusCode(401);
    }

    @Test
    void assertionFehlerWirdMitFehlerklasseGespeichert() {
        Response r = abwarten(starten("antrag-genehmigen"));

        r.then().body("lauf.status", equalTo("fehlgeschlagen"))
                .body("lauf.fehlerklasse", equalTo("assertion"))
                .body("lauf.fehlermeldung", equalTo("Status weicht ab"));
    }

    @Test
    void abgestuerzterProzessIstToolFehler() {
        abwarten(starten("absturz")).then()
                .body("lauf.status", equalTo("fehlgeschlagen"))
                .body("lauf.fehlerklasse", equalTo("tool"))
                .body("lauf.fehlermeldung", containsString("Exit-Code 3"));
    }

    @Test
    void zeitlimitBeendetDenLaufAlsUmgebungsfehler() {
        abwarten(starten("haengt")).then()
                .body("lauf.fehlerklasse", equalTo("umgebung"))
                .body("lauf.fehlermeldung", equalTo("Zeitlimit überschritten"));
    }

    @Test
    void verletzteSchnittstellenVersionIstToolFehler() {
        abwarten(starten("protokoll")).then()
                .body("lauf.fehlerklasse", equalTo("tool"))
                .body("lauf.fehlermeldung", containsString("Version"));
    }

    @Test
    void sseLiefertStatusUndSchritteBisZumEnde() {
        String id = starten("antrag-anlegen");

        String sse = ereignisse(id);

        assertTrue(sse.contains("event:schritt") || sse.contains("event: schritt"), sse);
        assertTrue(sse.contains("\"status\":\"wartend\""), sse);
        assertTrue(sse.contains("\"status\":\"laeuft\""), sse);
        assertTrue(sse.contains("\"name\":\"Antrag anlegen\""), sse);
        assertTrue(sse.contains("freie Ausgabe des Szenarios"), sse);
        assertTrue(sse.contains("Warnung auf stderr"), sse);
        assertTrue(sse.indexOf("\"status\":\"laeuft\"") < sse.indexOf("\"status\":\"bestanden\""), sse);
        assertTrue(sse.trim().endsWith("}"), "Der Strom endet mit dem Endstatus: " + sse);
        assertTrue(sse.lastIndexOf("\"status\":\"bestanden\"") > sse.lastIndexOf("\"name\":\"Antrag anlegen\""), sse);
    }

    @Test
    void sseEinesBeendetenLaufsWirdKomplettWiedergegeben() {
        String id = starten("antrag-genehmigen");
        abwarten(id);

        String sse = ereignisse(id);

        assertTrue(sse.contains("\"status\":\"fehlgeschlagen\""), sse);
        assertTrue(sse.contains("\"fehlerklasse\":\"assertion\""), sse);
    }

    @Test
    void letzterLaufJeSzenarioWirdGeliefert() {
        starten("antrag-genehmigen");
        String neuester = starten("antrag-genehmigen");
        abwarten(neuester);

        var antwort = auth().get("/api/laeufe/letzte").then().statusCode(200).extract().response();

        java.util.List<java.util.Map<String, Object>> laeufe = antwort.path("findAll { it.szenarioId == 'antrag-genehmigen' }");
        assertEquals(1, laeufe.size());
        assertEquals(neuester, laeufe.get(0).get("id"));
        assertEquals("fehlgeschlagen", laeufe.get(0).get("status"));
        given().get("/api/laeufe/letzte").then().statusCode(401);
    }

    @Test
    void sseFuerUnbekanntenLaufIst404() {
        auth().accept("text/event-stream").get("/api/laeufe/gibt-es-nicht/ereignisse").then().statusCode(404);
    }

    @Test
    void nurEinLaufZugleichWeitereWartenInDerReihenfolge() {
        String erster = starten("langsam");
        String zweiter = starten("antrag-anlegen");

        assertEquals("wartend", auth().get("/api/laeufe/" + zweiter).path("lauf.status"));
        Response ersterErgebnis = abwarten(erster);
        Response zweiterErgebnis = abwarten(zweiter);

        Instant ersterEnde = Instant.parse(ersterErgebnis.path("lauf.beendetAm"));
        Instant zweiterStart = Instant.parse(zweiterErgebnis.path("lauf.gestartetAm"));
        assertTrue(!zweiterStart.isBefore(ersterEnde), "Zweiter Lauf startete vor dem Ende des ersten");
    }

    private static void aufStatus(String id, String status) {
        Instant frist = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(frist)) {
            Response r = auth().get("/api/laeufe/" + id);
            // "laeuft" gilt erst, wenn der Kindprozess seinen ersten Schritt gemeldet hat
            if (status.equals(r.path("lauf.status"))
                    && (!status.equals("laeuft") || !r.<java.util.List<?>>path("schritte").isEmpty())) {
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
        aufStatus(erster, "laeuft");
        String zweiter = starten("antrag-anlegen");
        String dritter = starten("antrag-genehmigen");

        auth().get("/api/laeufe/warteschlange").then().statusCode(200)
                .body("aktuell.id", equalTo(erster))
                .body("wartend.id", equalTo(java.util.List.of(zweiter, dritter)))
                .body("wartend.status", equalTo(java.util.List.of("wartend", "wartend")));
        given().get("/api/laeufe/warteschlange").then().statusCode(401);

        auth().post("/api/laeufe/" + erster + "/abbruch").then().statusCode(202);
        abwarten(dritter);
        auth().get("/api/laeufe/warteschlange").then().body("aktuell", nullValue()).body("wartend", hasSize(0));
    }

    @Test
    void abbruchBeendetDenLaufendenLaufMitErhaltenemProtokoll() {
        String id = starten("haengt");
        aufStatus(id, "laeuft");

        auth().post("/api/laeufe/" + id + "/abbruch").then().statusCode(202);

        Response r = abwarten(id);
        r.then().body("lauf.status", equalTo("fehlgeschlagen"))
                .body("lauf.fehlermeldung", equalTo("Vom Nutzer abgebrochen"))
                .body("lauf.fehlerklasse", equalTo("abbruch"))
                .body("lauf.gestartetAm", notNullValue())
                .body("schritte.name", hasItem("Hängt"));
        String sse = ereignisse(id);
        assertTrue(sse.contains("\"status\":\"wartend\"") && sse.contains("\"status\":\"laeuft\""), sse);
        assertTrue(sse.contains("Vom Nutzer abgebrochen"), sse);
        assertTrue(sse.contains("\"fehlerklasse\":\"abbruch\""), sse);
    }

    @Test
    void abbruchEinesWartendenLaufsStartetIhnNie() {
        String erster = starten("haengt");
        aufStatus(erster, "laeuft");
        String zweiter = starten("antrag-anlegen");

        auth().post("/api/laeufe/" + zweiter + "/abbruch").then().statusCode(202);

        auth().get("/api/laeufe/" + zweiter).then().body("lauf.status", equalTo("fehlgeschlagen"))
                .body("lauf.fehlermeldung", equalTo("Vom Nutzer abgebrochen"))
                .body("lauf.fehlerklasse", equalTo("abbruch"))
                .body("lauf.gestartetAm", nullValue());
        auth().get("/api/laeufe/warteschlange").then().body("wartend", hasSize(0));
        auth().post("/api/laeufe/" + erster + "/abbruch").then().statusCode(202);
        abwarten(erster);
        auth().get("/api/laeufe/" + zweiter).then().body("lauf.status", equalTo("fehlgeschlagen"))
                .body("lauf.gestartetAm", nullValue());
    }

    @Test
    void abbruchLoestKeinUndoAus() {
        String id = starten("haengt");
        aufStatus(id, "laeuft");
        auth().post("/api/laeufe/" + id + "/abbruch").then().statusCode(202);
        abwarten(id);

        String sse = ereignisse(id);

        assertTrue(!sse.contains("undo"), sse);
        assertTrue(sse.lastIndexOf("event:status") > sse.lastIndexOf("event:schritt")
                || sse.lastIndexOf("event: status") > sse.lastIndexOf("event: schritt"), sse);
    }

    @Test
    void abbruchBeendeterOderUnbekannterLaeufeWirdAbgelehnt() {
        String id = starten("antrag-anlegen");
        abwarten(id);

        auth().post("/api/laeufe/" + id + "/abbruch").then().statusCode(409);
        auth().post("/api/laeufe/gibt-es-nicht/abbruch").then().statusCode(404);
        given().post("/api/laeufe/" + id + "/abbruch").then().statusCode(401);
    }

    @Test
    void kindprozessBekommtLaufUmgebungOhneBackendSecrets() {
        String id = starten("umgebung");
        abwarten(id);

        String sse = ereignisse(id);

        assertTrue(sse.contains("BASIS_LAUF_ID=" + id), sse);
        assertTrue(sse.contains("BASIS_APP_URL=https://app.test.example/portal"), sse);
        assertTrue(sse.contains("BASIS_AUTH_PASSWORD=-"), sse);
        assertTrue(sse.contains("BASIS_ARTEFAKTE=an"), sse);
    }

    @Test
    void sessionsVerzeichnisIstNurFuerDenContainerBenutzerLesbar() throws Exception {
        String id = starten("umgebung");
        abwarten(id);

        Path sessions = Path.of(ConfigProvider.getConfig().getValue("basis.daten.pfad", String.class), "sessions");

        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(sessions)));
    }

    @Test
    void loopbackNimmtNurDasTokenDesLaufendenLaufsAn() {
        String id = starten("loopback");

        Response r = abwarten(id);

        r.then().body("lauf.status", equalTo("bestanden"))
                .body("schritte.name", hasItem("Über Loopback"));
        // Nach dem Lauf ist das Token ungültig.
        given().contentType(ContentType.JSON)
                .header("Authorization", "Bearer irgendwas")
                .body("{\"basis\":1,\"typ\":\"schritt\",\"name\":\"x\",\"status\":\"ok\"}")
                .post("/intern/laeufe/" + id + "/ereignisse").then().statusCode(401);
    }

    @Test
    void undoEintraegeStehenImProtokollUndImLiveStrom() {
        String id = starten("undo");

        abwarten(id).then().body("lauf.status", equalTo("bestanden"));

        auth().get("/api/laeufe/" + id + "/protokoll").then().statusCode(200)
                .body("size()", equalTo(2))
                .body("[0].nr", equalTo(1))
                .body("[0].typ", equalTo("antrag"))
                .body("[0].id", equalTo("4711"))
                .body("[0].handler", equalTo("undo/antrag.ts"))
                .body("[0].params.antragId", equalTo("4711"))
                .body("[1].typ", equalTo("dokument"))
                .body("[1].params.size()", equalTo(0));
        String sse = ereignisse(id);
        assertTrue(sse.contains("event:undo") || sse.contains("event: undo"), sse);
        assertTrue(sse.contains("\"handler\":\"undo/dokument.ts\""), sse);
        given().get("/api/laeufe/" + id + "/protokoll").then().statusCode(401);
        auth().get("/api/laeufe/gibt-es-nicht/protokoll").then().statusCode(404);
    }

    private static String starten(String szenarioId, boolean datenModus) {
        return auth().contentType(ContentType.JSON)
                .body("{\"szenarioId\":\"" + szenarioId + "\",\"datenModus\":" + datenModus + "}")
                .post("/api/laeufe").then().statusCode(202).extract().path("id");
    }

    @Test
    void imDatenModusEndetDerLaufAnDataReadyUndMeldetDieErgebnisse() {
        String id = starten("daten", true);

        abwarten(id).then()
                .body("lauf.status", equalTo("bestanden"))
                .body("lauf.datenModus", equalTo(true))
                .body("schritte.name", contains("Daten anlegen"))
                .body("ergebnisse.size()", equalTo(3))
                .body("ergebnisse[0].art", equalTo("id"))
                .body("ergebnisse[0].name", equalTo("Antrag"))
                .body("ergebnisse[0].wert", equalTo("4711"))
                .body("ergebnisse[1].art", equalTo("login"))
                .body("ergebnisse[2].art", equalTo("link"))
                .body("ergebnisse[2].wert", equalTo("https://app.example/antraege/4711"));
        String sse = ereignisse(id);
        assertTrue(sse.contains("event:ergebnis") || sse.contains("event: ergebnis"), sse);
        assertTrue(sse.contains("BASIS_DATEN_MODUS=1"), sse);
        assertTrue(!sse.contains("Antrag einreichen"), sse);
    }

    @Test
    void imNormalenModusLaeuftDasSzenarioWeiter() {
        String id = starten("daten");

        abwarten(id).then()
                .body("lauf.status", equalTo("bestanden"))
                .body("lauf.datenModus", equalTo(false))
                .body("schritte.name", contains("Daten anlegen", "Antrag einreichen"))
                .body("ergebnisse.size()", equalTo(3));
        assertTrue(ereignisse(id).contains("BASIS_DATEN_MODUS=-"));
    }

    @Test
    void datenModusFalseImManifestLehntDenDatenModusAb() {
        auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"ohne-daten-modus\",\"datenModus\":true}")
                .post("/api/laeufe").then().statusCode(400);
        String id = starten("ohne-daten-modus");
        abwarten(id).then().body("lauf.status", equalTo("bestanden")).body("lauf.datenModus", equalTo(false));
    }

    @Test
    void szenarienMeldenDenDatenModus() {
        auth().get("/api/szenarien").then().statusCode(200)
                .body("find { it.id == 'daten' }.datenModus", equalTo(true))
                .body("find { it.id == 'ohne-daten-modus' }.datenModus", equalTo(false));
    }

    @Test
    void undoEndpunktVerlangtTokenUndBegrenztDenBody() {
        String id = starten("langsam");
        String body = "{\"basis\":1,\"typ\":\"t\",\"id\":\"1\",\"handler\":\"h\"}";
        given().contentType(ContentType.JSON).body(body).post("/intern/laeufe/" + id + "/undo").then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Bearer x").body(body)
                .post("/intern/laeufe/" + id + "/undo").then().statusCode(401);
        abwarten(id);
        assertEquals(0, ((java.util.List<?>) auth().get("/api/laeufe/" + id + "/protokoll").path("$")).size());

        String gross = "{\"basis\":1,\"typ\":\"t\",\"id\":\"1\",\"handler\":\"h\",\"params\":{\"x\":\""
                + "x".repeat(1_200_000) + "\"}}";
        // Der Server weist den Body vor dem Lesen ab und trennt, der Client sieht je nach Timing 413 oder einen Abbruch.
        try {
            given().contentType(ContentType.JSON).body(gross).post("/intern/laeufe/" + id + "/undo").then()
                    .statusCode(413);
        } catch (Exception e) {
            assertTrue(e instanceof java.net.SocketException || e.getCause() instanceof java.net.SocketException, e.toString());
        }
    }

    @Test
    void loopbackOhneOderMitUnbekanntemTokenIstAbgelehnt() {
        String body = "{\"basis\":1,\"typ\":\"start\"}";
        given().contentType(ContentType.JSON).body(body).post("/intern/laeufe/unbekannt/ereignisse")
                .then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Bearer x").body(body)
                .post("/intern/laeufe/unbekannt/ereignisse").then().statusCode(401);
        given().contentType(ContentType.JSON).header("Authorization", "Basic dGVzdGVyOmdlaGVpbS1iYXNpYw==")
                .body(body).post("/intern/laeufe/unbekannt/ereignisse").then().statusCode(401);
    }

    @Test
    void unterInternLiegenNurTokenGeschuetzteLoopbackEndpunkte() {
        String body = "{\"basis\":1,\"typ\":\"start\"}";
        for (String pfad : new String[] {"/intern/laeufe/x/ereignisse", "/intern/laeufe/x/undo"}) {
            given().contentType(ContentType.JSON).body(body).post(pfad).then().statusCode(401);
        }
        for (String pfad : new String[] {"/intern", "/intern/laeufe/x", "/intern/laeufe/x/ereignisse",
                "/intern/laeufe/x/undo", "/intern/status", "/intern/konfiguration"}) {
            int status = given().get(pfad).then().extract().statusCode();
            assertTrue(status == 404 || status == 405, pfad + " lieferte " + status);
        }
    }

    @Test
    void personasDesManifestsGehenAnDieRuntime() {
        String id = starten("umgebung");
        abwarten(id);

        assertTrue(ereignisse(id).contains("BASIS_PERSONAS_DEKLARIERT=[\\\"antragsteller\\\"]"), ereignisse(id));
    }

    @Test
    void ereignisstromIstNichtOeffentlichUndHealthBleibtOffen() {
        given().get("/q/health").then().statusCode(200);
        given().get("/api/laeufe/x/ereignisse").then().statusCode(401);
    }
}
