package com.echoton.basis.status;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/** API-Seam-Test, siehe README "Test-Konventionen". */
@QuarkusTest
class StatusApiTest {

    @Test
    void statusLiefertPlatzhalter() {
        given().auth().preemptive().basic("tester", "geheim")
            .when().get("/api/status")
            .then()
            .statusCode(200)
            .body("status", equalTo("platzhalter"));
    }

    @Test
    void healthcheckIstErreichbar() {
        given().auth().preemptive().basic("tester", "geheim")
            .when().get("/q/health")
            .then()
            .statusCode(200)
            .body("status", equalTo("UP"));
    }
}
