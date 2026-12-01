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
        given().when().get("/api/szenarien").then().statusCode(401);
    }

    @Test
    void szenarienMitFalschemPasswortWerdenAbgelehnt() {
        given().auth().preemptive().basic("tester", "falsch")
            .when().get("/api/szenarien").then().statusCode(401);
    }

    @Test
    void szenarienMitFalschemBenutzerWerdenAbgelehnt() {
        given().auth().preemptive().basic("anderer", "geheim-basic")
            .when().get("/api/szenarien").then().statusCode(401);
    }

    @Test
    void szenarienLiefernPfadTitelTagsUndText() {
        given().auth().preemptive().basic("tester", "geheim-basic")
            .when().get("/api/szenarien")
            .then()
            .statusCode(200)
            .body("", hasSize(19))
            .body("[0].id", equalTo("antrag-anlegen"))
            .body("[0].titel", equalTo("Antrag anlegen"))
            .body("[0].pfad", contains("Anträge", "Erfassung", "Antrag anlegen"))
            .body("[0].tags", contains("smoke"))
            .body("[0].text", equalTo("Der Antragsteller legt einen neuen Antrag an.\n"))
            .body("[0].reversibilitaet", equalTo("vollstaendig"))
            .body("[0].verfuegbar", equalTo(true))
            .body("[0].nichtVerfuegbarGrund", org.hamcrest.Matchers.nullValue())
            .body("[1].tags", empty());
    }

    @Test
    void szenarienZeigenReversibilitaetUndVoraussetzungen() {
        var r = given().auth().preemptive().basic("tester", "geheim-basic")
            .when().get("/api/szenarien").then().statusCode(200);
        r.body("find { it.id == 'unwiderruflich' }.reversibilitaet", equalTo("nicht-moeglich"))
            .body("find { it.id == 'ohne-angabe' }.reversibilitaet", equalTo("nicht-moeglich"))
            .body("find { it.id == 'teilweise' }.reversibilitaet", equalTo("teilweise"))
            .body("find { it.id == 'persona-fehlt' }.voraussetzungen.personas", contains("antragsteller", "sachbearbeiter"))
            .body("find { it.id == 'stammdatum-fehlt' }.voraussetzungen.stammdaten", contains("kundenstamm", "mandant-x"));
    }

    @Test
    void szenarioMitDbVoraussetzungIstOhneDbZugangNichtVerfuegbar() {
        given().auth().preemptive().basic("tester", "geheim-basic")
            .when().get("/api/szenarien")
            .then().statusCode(200)
            .body("find { it.id == 'mit-db' }.verfuegbar", equalTo(false))
            .body("find { it.id == 'mit-db' }.nichtVerfuegbarGrund", equalTo("Kein Zugang zur Kunden-DB konfiguriert"))
            .body("find { it.id == 'mit-db' }.voraussetzungen.datenbank", equalTo(true))
            .body("findAll { it.verfuegbar == false }", hasSize(1));
    }

    @Test
    void statusUndKonfigurationVerlangenZugang() {
        given().when().get("/api/status").then().statusCode(401);
        given().when().get("/api/konfiguration").then().statusCode(401);
    }
}
