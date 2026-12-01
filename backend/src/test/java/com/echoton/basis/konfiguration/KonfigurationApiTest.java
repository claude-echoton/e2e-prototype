package com.echoton.basis.konfiguration;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/** API-Seam-Test, siehe README "Test-Konventionen". */
@QuarkusTest
class KonfigurationApiTest {

    @Test
    void konfigurationZeigtNichtGeheimeWerte() {
        given().auth().preemptive().basic("tester", "geheim-basic")
            .when().get("/api/konfiguration")
            .then()
            .statusCode(200)
            .body("appUrl", equalTo("https://app.test.example/portal"))
            .body("retentionTage", equalTo(14))
            .body("szenarioZeitlimitMinuten", equalTo(10))
            .body("draftSichtbar", equalTo(true))
            .body("supportEmail", equalTo("support@echoton.example"))
            .body("personas[0].name", equalTo("antragsteller"))
            .body("personas[0].benutzername", equalTo("a.muster"));
    }

    @Test
    void konfigurationLiefertKeineSecrets() {
        String body = given().auth().preemptive().basic("tester", "geheim-basic").when().get("/api/konfiguration").then().statusCode(200).extract().asString();

        org.hamcrest.MatcherAssert.assertThat(body, not(containsString("geheim")));
        org.hamcrest.MatcherAssert.assertThat(body, not(containsString("passwort")));
    }

    @Test
    void healthcheckMeldetUpBeiGueltigerKonfiguration() {
        given()
            .when().get("/q/health")
            .then()
            .statusCode(200)
            .body("status", equalTo("UP"));
    }
}
