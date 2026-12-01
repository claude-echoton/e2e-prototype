package com.echoton.basis.szenario;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/** API-Seam-Test, siehe README "Test-Konventionen". */
@QuarkusTest
class SzenarioApiTest {

    @Test
    void szenarienOhneZugangWerdenAbgelehnt() {
        given().when().get("/api/scenarios").then().statusCode(401);
    }

    @Test
    void szenarienMitFalschemPasswortWerdenAbgelehnt() {
        given().auth().preemptive().basic("tester", "falsch")
            .when().get("/api/scenarios").then().statusCode(401);
    }

    @Test
    void szenarienMitFalschemBenutzerWerdenAbgelehnt() {
        given().auth().preemptive().basic("anderer", "geheim-basic")
            .when().get("/api/scenarios").then().statusCode(401);
    }

    @Test
    void szenarienLiefernPfadTitelTagsUndText() {
        given().auth().preemptive().basic("tester", "geheim-basic")
            .when().get("/api/scenarios")
            .then()
            .statusCode(200)
            .body("", hasSize(20))
            .body("[0].id", equalTo("antrag-anlegen"))
            .body("[0].title", equalTo("Antrag anlegen"))
            .body("[0].path", contains("Anträge", "Erfassung", "Antrag anlegen"))
            .body("[0].tags", contains("smoke"))
            .body("[0].text", equalTo("Der Antragsteller legt einen neuen Antrag an.\n"))
            .body("[0].reversibility", equalTo("full"))
            .body("[0].available", equalTo(true))
            .body("[0].unavailableReason", org.hamcrest.Matchers.nullValue())
            .body("[1].tags", empty());
    }

    @Test
    void szenarienZeigenReversibilitaetUndVoraussetzungen() {
        var r = given().auth().preemptive().basic("tester", "geheim-basic")
            .when().get("/api/scenarios").then().statusCode(200);
        r.body("find { it.id == 'unwiderruflich' }.reversibility", equalTo("none"))
            .body("find { it.id == 'ohne-angabe' }.reversibility", equalTo("none"))
            .body("find { it.id == 'teilweise' }.reversibility", equalTo("partial"))
            .body("find { it.id == 'persona-fehlt' }.prerequisites.personas", contains("antragsteller", "sachbearbeiter"))
            .body("find { it.id == 'stammdatum-fehlt' }.prerequisites.masterData", contains("kundenstamm", "mandant-x"));
    }

    @Test
    void szenarioMitDbVoraussetzungIstOhneDbZugangNichtVerfuegbar() {
        given().auth().preemptive().basic("tester", "geheim-basic")
            .when().get("/api/scenarios")
            .then().statusCode(200)
            .body("find { it.id == 'mit-db' }.available", equalTo(false))
            .body("find { it.id == 'mit-db' }.unavailableReason", equalTo("Kein Zugang zur Kunden-DB konfiguriert"))
            .body("find { it.id == 'mit-db' }.prerequisites.database", equalTo(true))
            .body("findAll { it.available == false }", hasSize(1));
    }

    @Test
    void statusUndKonfigurationVerlangenZugang() {
        given().when().get("/api/status").then().statusCode(401);
        given().when().get("/api/config").then().statusCode(401);
    }
}
