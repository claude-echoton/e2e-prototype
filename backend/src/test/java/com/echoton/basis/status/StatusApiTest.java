package com.echoton.basis.status;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/** API seam test, see README "Test-Konventionen". */
@QuarkusTest
class StatusApiTest {

    @Test
    void statusDeliversPlaceholder() {
        given().auth().preemptive().basic("tester", "s3cret-basic")
            .when().get("/api/status")
            .then()
            .statusCode(200)
            .body("status", equalTo("platzhalter"));
    }

    @Test
    void healthcheckIsReachableWithoutAccess() {
        given()
            .when().get("/q/health")
            .then()
            .statusCode(200)
            .body("status", equalTo("UP"));
    }
}
