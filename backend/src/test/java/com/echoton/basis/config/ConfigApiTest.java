package com.echoton.basis.config;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/** API seam test, see README "Test-Konventionen". */
@QuarkusTest
class ConfigApiTest {

    @Test
    void configurationShowsNonSecretValues() {
        given().auth().preemptive().basic("tester", "s3cret-basic")
            .when().get("/api/config")
            .then()
            .statusCode(200)
            .body("appUrl", equalTo("https://app.test.example/portal"))
            .body("retentionDays", equalTo(14))
            .body("scenarioTimeLimitMinutes", equalTo(10))
            .body("draftVisible", equalTo(true))
            .body("supportEmail", equalTo("support@echoton.example"))
            .body("personas[0].name", equalTo("antragsteller"))
            .body("personas[0].username", equalTo("a.muster"));
    }

    @Test
    void configurationDeliversNoSecrets() {
        String body = given().auth().preemptive().basic("tester", "s3cret-basic").when().get("/api/config").then().statusCode(200).extract().asString();

        org.hamcrest.MatcherAssert.assertThat(body, not(containsString("s3cret")));
        org.hamcrest.MatcherAssert.assertThat(body, not(containsString("password")));
    }

    @Test
    void healthcheckReportsUpForValidConfiguration() {
        given()
            .when().get("/q/health")
            .then()
            .statusCode(200)
            .body("status", equalTo("UP"));
    }
}
