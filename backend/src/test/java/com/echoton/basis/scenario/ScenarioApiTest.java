package com.echoton.basis.scenario;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/** API seam test, see README "Test-Konventionen". */
@QuarkusTest
class ScenarioApiTest {

    @Test
    void scenariosWithoutAccessAreRejected() {
        given().when().get("/api/scenarios").then().statusCode(401);
    }

    @Test
    void scenariosWithWrongPasswordAreRejected() {
        given().auth().preemptive().basic("tester", "wrong")
            .when().get("/api/scenarios").then().statusCode(401);
    }

    @Test
    void scenariosWithWrongUserAreRejected() {
        given().auth().preemptive().basic("other", "s3cret-basic")
            .when().get("/api/scenarios").then().statusCode(401);
    }

    @Test
    void scenariosDeliverPathTitleTagsAndText() {
        given().auth().preemptive().basic("tester", "s3cret-basic")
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
    void scenariosShowReversibilityAndPrerequisites() {
        var r = given().auth().preemptive().basic("tester", "s3cret-basic")
            .when().get("/api/scenarios").then().statusCode(200);
        r.body("find { it.id == 'irreversible' }.reversibility", equalTo("none"))
            .body("find { it.id == 'unspecified' }.reversibility", equalTo("none"))
            .body("find { it.id == 'partial' }.reversibility", equalTo("partial"))
            .body("find { it.id == 'persona-missing' }.prerequisites.personas", contains("antragsteller", "sachbearbeiter"))
            .body("find { it.id == 'master-data-missing' }.prerequisites.masterData", contains("kundenstamm", "mandant-x"));
    }

    @Test
    void scenarioWithDbPrerequisiteIsUnavailableWithoutDbAccess() {
        given().auth().preemptive().basic("tester", "s3cret-basic")
            .when().get("/api/scenarios")
            .then().statusCode(200)
            .body("find { it.id == 'with-db' }.available", equalTo(false))
            .body("find { it.id == 'with-db' }.unavailableReason", equalTo("Kein Zugang zur Kunden-DB konfiguriert"))
            .body("find { it.id == 'with-db' }.prerequisites.database", equalTo(true))
            .body("findAll { it.available == false }", hasSize(1));
    }

    @Test
    void statusAndConfigurationRequireAccess() {
        given().when().get("/api/status").then().statusCode(401);
        given().when().get("/api/config").then().statusCode(401);
    }
}
