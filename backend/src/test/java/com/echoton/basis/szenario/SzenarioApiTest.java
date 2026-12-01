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
            .body("", hasSize(10))
            .body("[0].id", equalTo("antrag-anlegen"))
            .body("[0].titel", equalTo("Antrag anlegen"))
            .body("[0].pfad", contains("Anträge", "Erfassung", "Antrag anlegen"))
            .body("[0].tags", contains("smoke"))
            .body("[0].text", equalTo("Der Antragsteller legt einen neuen Antrag an.\n"))
            .body("[1].tags", empty());
    }

    @Test
    void statusUndKonfigurationVerlangenZugang() {
        given().when().get("/api/status").then().statusCode(401);
        given().when().get("/api/konfiguration").then().statusCode(401);
    }
}
