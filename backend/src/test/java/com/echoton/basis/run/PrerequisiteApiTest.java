package com.echoton.basis.run;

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

/** API seam test for reversibility confirmation, prerequisite check and availability at start. */
@QuarkusTest
class PrerequisiteApiTest {

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "s3cret-basic");
    }

    private static Response startRequest(String body) {
        return auth().contentType(ContentType.JSON).body(body).post("/api/runs");
    }

    private static Response awaitFinished(String id) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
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
        throw new AssertionError("Run " + id + " did not finish in time");
    }

    @Test
    void startWithoutUndoRequiresConfirmation() {
        startRequest("{\"scenarioId\":\"irreversible\"}").then().statusCode(409);
        startRequest("{\"scenarioId\":\"irreversible\",\"confirmed\":false}").then().statusCode(409);
        startRequest("{\"scenarioId\":\"unspecified\"}").then().statusCode(409);
    }

    @Test
    void confirmedStartWithoutUndoRuns() {
        String id = startRequest("{\"scenarioId\":\"irreversible\",\"confirmed\":true}").then().statusCode(202)
                .extract().path("id");

        awaitFinished(id).then().body("run.status", equalTo("passed"));
    }

    @Test
    void partiallyAndFullyReversibleStartWithoutConfirmation() {
        for (String scenario : new String[] {"partial", "antrag-anlegen"}) {
            String id = startRequest("{\"scenarioId\":\"" + scenario + "\"}").then().statusCode(202)
                    .extract().path("id");
            awaitFinished(id).then().body("run.status", equalTo("passed"));
        }
    }

    @Test
    void missingPersonaAndMasterDataEndRunBeforeCreatingAsEnvironmentError() {
        String id = startRequest("{\"scenarioId\":\"persona-missing\"}").then().statusCode(202).extract().path("id");

        awaitFinished(id).then().body("run.status", equalTo("failed"))
                .body("run.errorClass", equalTo("environment"))
                .body("run.errorMessage",
                        equalTo("Voraussetzung nicht erfüllt: Persona 'sachbearbeiter' ist nicht konfiguriert"))
                .body("steps", empty())
                .body("results", empty());
        auth().get("/api/runs/" + id + "/run-log").then().statusCode(200).body("", empty());
    }

    @Test
    void missingMasterDataIsReportedAsEnvironmentError() {
        String id = startRequest("{\"scenarioId\":\"master-data-missing\"}").then().statusCode(202)
                .extract().path("id");

        awaitFinished(id).then().body("run.errorClass", equalTo("environment"))
                .body("run.errorMessage", equalTo("Voraussetzung nicht erfüllt: Stammdatum 'mandant-x' ist nicht bestätigt"))
                .body("results", hasSize(0));
    }

    @Test
    void missingPrerequisiteAlsoAppliesInDataMode() {
        String id = startRequest("{\"scenarioId\":\"persona-missing\",\"dataMode\":true}").then().statusCode(202)
                .extract().path("id");

        awaitFinished(id).then().body("run.errorClass", equalTo("environment")).body("results", hasSize(0));
    }

    @Test
    void metPrerequisitesLetTheRunStart() {
        String id = startRequest("{\"scenarioId\":\"prerequisite-met\"}").then().statusCode(202)
                .extract().path("id");

        awaitFinished(id).then().body("run.status", equalTo("passed"));
    }

    @Test
    void scenarioWithDbPrerequisiteIsNotStartableWithoutDbAccess() {
        startRequest("{\"scenarioId\":\"with-db\",\"confirmed\":true}").then().statusCode(409);
    }
}
