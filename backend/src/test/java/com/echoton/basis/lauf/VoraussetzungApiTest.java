package com.echoton.basis.lauf;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** API-Seam-Test für Reversibilitäts-Bestätigung, Voraussetzungs-Check und Verfügbarkeit beim Start. */
@QuarkusTest
class VoraussetzungApiTest {

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "geheim-basic");
    }

    private static Response startAnfrage(String body) {
        return auth().contentType(ContentType.JSON).body(body).post("/api/laeufe");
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

    @Test
    void startOhneRueckbauVerlangtBestaetigung() {
        startAnfrage("{\"szenarioId\":\"unwiderruflich\"}").then().statusCode(409);
        startAnfrage("{\"szenarioId\":\"unwiderruflich\",\"bestaetigt\":false}").then().statusCode(409);
        startAnfrage("{\"szenarioId\":\"ohne-angabe\"}").then().statusCode(409);
    }

    @Test
    void bestaetigterStartOhneRueckbauLaeuft() {
        String id = startAnfrage("{\"szenarioId\":\"unwiderruflich\",\"bestaetigt\":true}").then().statusCode(202)
                .extract().path("id");

        abwarten(id).then().body("lauf.status", equalTo("bestanden"));
    }

    @Test
    void teilweiseUndVollstaendigRueckbaubareStartenOhneBestaetigung() {
        for (String szenario : new String[] {"teilweise", "antrag-anlegen"}) {
            String id = startAnfrage("{\"szenarioId\":\"" + szenario + "\"}").then().statusCode(202)
                    .extract().path("id");
            abwarten(id).then().body("lauf.status", equalTo("bestanden"));
        }
    }

    @Test
    void fehlendePersonaUndStammdatumBeendenDenLaufVorDemAnlegenAlsUmgebungsfehler() {
        String id = startAnfrage("{\"szenarioId\":\"persona-fehlt\"}").then().statusCode(202).extract().path("id");

        abwarten(id).then().body("lauf.status", equalTo("fehlgeschlagen"))
                .body("lauf.fehlerklasse", equalTo("umgebung"))
                .body("lauf.fehlermeldung",
                        equalTo("Voraussetzung nicht erfüllt: Persona 'sachbearbeiter' ist nicht konfiguriert"))
                .body("schritte", empty())
                .body("ergebnisse", empty());
        auth().get("/api/laeufe/" + id + "/protokoll").then().statusCode(200).body("", empty());
    }

    @Test
    void fehlendesStammdatumWirdAlsUmgebungsfehlerGemeldet() {
        String id = startAnfrage("{\"szenarioId\":\"stammdatum-fehlt\"}").then().statusCode(202)
                .extract().path("id");

        abwarten(id).then().body("lauf.fehlerklasse", equalTo("umgebung"))
                .body("lauf.fehlermeldung", equalTo("Voraussetzung nicht erfüllt: Stammdatum 'mandant-x' ist nicht bestätigt"))
                .body("ergebnisse", hasSize(0));
    }

    @Test
    void fehlendeVoraussetzungGiltAuchImDatenModus() {
        String id = startAnfrage("{\"szenarioId\":\"persona-fehlt\",\"datenModus\":true}").then().statusCode(202)
                .extract().path("id");

        abwarten(id).then().body("lauf.fehlerklasse", equalTo("umgebung")).body("ergebnisse", hasSize(0));
    }

    @Test
    void erfuellteVoraussetzungenLassenDenLaufStarten() {
        String id = startAnfrage("{\"szenarioId\":\"voraussetzung-erfuellt\"}").then().statusCode(202)
                .extract().path("id");

        abwarten(id).then().body("lauf.status", equalTo("bestanden"));
    }

    @Test
    void szenarioMitDbVoraussetzungIstOhneDbZugangNichtStartbar() {
        startAnfrage("{\"szenarioId\":\"mit-db\",\"bestaetigt\":true}").then().statusCode(409);
    }
}
