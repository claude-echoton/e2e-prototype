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
        return auth().contentType(ContentType.JSON).body(body).post("/api/runs");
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

    @Test
    void startOhneRueckbauVerlangtBestaetigung() {
        startAnfrage("{\"scenarioId\":\"unwiderruflich\"}").then().statusCode(409);
        startAnfrage("{\"scenarioId\":\"unwiderruflich\",\"confirmed\":false}").then().statusCode(409);
        startAnfrage("{\"scenarioId\":\"ohne-angabe\"}").then().statusCode(409);
    }

    @Test
    void bestaetigterStartOhneRueckbauLaeuft() {
        String id = startAnfrage("{\"scenarioId\":\"unwiderruflich\",\"confirmed\":true}").then().statusCode(202)
                .extract().path("id");

        abwarten(id).then().body("run.status", equalTo("passed"));
    }

    @Test
    void teilweiseUndVollstaendigRueckbaubareStartenOhneBestaetigung() {
        for (String szenario : new String[] {"teilweise", "antrag-anlegen"}) {
            String id = startAnfrage("{\"scenarioId\":\"" + szenario + "\"}").then().statusCode(202)
                    .extract().path("id");
            abwarten(id).then().body("run.status", equalTo("passed"));
        }
    }

    @Test
    void fehlendePersonaUndStammdatumBeendenDenLaufVorDemAnlegenAlsUmgebungsfehler() {
        String id = startAnfrage("{\"scenarioId\":\"persona-fehlt\"}").then().statusCode(202).extract().path("id");

        abwarten(id).then().body("run.status", equalTo("failed"))
                .body("run.errorClass", equalTo("environment"))
                .body("run.errorMessage",
                        equalTo("Voraussetzung nicht erfüllt: Persona 'sachbearbeiter' ist nicht konfiguriert"))
                .body("steps", empty())
                .body("results", empty());
        auth().get("/api/runs/" + id + "/run-log").then().statusCode(200).body("", empty());
    }

    @Test
    void fehlendesStammdatumWirdAlsUmgebungsfehlerGemeldet() {
        String id = startAnfrage("{\"scenarioId\":\"stammdatum-fehlt\"}").then().statusCode(202)
                .extract().path("id");

        abwarten(id).then().body("run.errorClass", equalTo("environment"))
                .body("run.errorMessage", equalTo("Voraussetzung nicht erfüllt: Stammdatum 'mandant-x' ist nicht bestätigt"))
                .body("results", hasSize(0));
    }

    @Test
    void fehlendeVoraussetzungGiltAuchImDatenModus() {
        String id = startAnfrage("{\"scenarioId\":\"persona-fehlt\",\"dataMode\":true}").then().statusCode(202)
                .extract().path("id");

        abwarten(id).then().body("run.errorClass", equalTo("environment")).body("results", hasSize(0));
    }

    @Test
    void erfuellteVoraussetzungenLassenDenLaufStarten() {
        String id = startAnfrage("{\"scenarioId\":\"voraussetzung-erfuellt\"}").then().statusCode(202)
                .extract().path("id");

        abwarten(id).then().body("run.status", equalTo("passed"));
    }

    @Test
    void szenarioMitDbVoraussetzungIstOhneDbZugangNichtStartbar() {
        startAnfrage("{\"scenarioId\":\"mit-db\",\"confirmed\":true}").then().statusCode(409);
    }
}
