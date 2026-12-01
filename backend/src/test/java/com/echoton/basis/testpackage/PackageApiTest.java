package com.echoton.basis.testpackage;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;

import com.echoton.basis.run.Run;
import com.echoton.basis.run.RunRepository;
import com.echoton.basis.run.RunStatus;
import com.echoton.basis.run.RunLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** API seam test for package management and update hints with visible drafts (test configuration). */
@QuarkusTest
class PackageApiTest {

    @Inject
    RunRepository runs;
    @Inject
    RunLogRepository runLog;
    @Inject
    ObjectMapper json;

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "s3cret-basic");
    }

    @Test
    void packageRequiresAccess() {
        given().when().get("/api/package").then().statusCode(401);
    }

    @Test
    void packageDeliversVersionsAndRuntime() {
        auth().get("/api/package").then().statusCode(200)
                .body("name", equalTo("test-package"))
                .body("version", equalTo("1.2.3"))
                .body("runtime", equalTo(">=0.1.0 <1.0.0"))
                .body("runtimeVersion", equalTo("0.1.0"));
    }

    @Test
    void draftIsVisibleWithConfiguration() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("find { it.id == 'draft-scenario' }.status", equalTo("draft"))
                .body("find { it.id == 'antrag-anlegen' }.status", equalTo("released"));
    }

    @Test
    void outdatedCodeIsFlagged() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("find { it.id == 'antrag-anlegen' }.outdated", equalTo(false))
                .body("find { it.id == 'antrag-genehmigen' }.outdated", equalTo(true))
                .body("find { it.id == 'environment' }.outdated", equalTo(false));
    }

    @Test
    void textHashNeverAppearsInJson() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("[0].textHash", org.hamcrest.Matchers.nullValue());
    }

    @Test
    void removedHandlerOfOpenRunLogsWarns() throws Exception {
        String id = UUID.randomUUID().toString();
        runs.create(new Run(id, "antrag-anlegen", "abc", "1.2.3", null, false, RunStatus.WAITING, null, null,
                Instant.now(), null, null));
        runLog.append(id, "antrag", "1", "undo/removed-from-package.ts", json.createObjectNode(), Instant.now());
        runLog.append(id, "antrag", "2", "undo/present.ts", json.createObjectNode(), Instant.now());
        try {
            auth().get("/api/package").then().statusCode(200)
                    .body("warnings", hasItem(containsString("'undo/removed-from-package.ts' fehlt im Paket")))
                    .body("warnings", not(hasItem(containsString("undo/present.ts"))));
        } finally {
            runLog.discard(id, Instant.now());
        }
        auth().get("/api/package").then().statusCode(200)
                .body("warnings", not(hasItem(containsString("undo/removed-from-package.ts"))));
    }

    @Test
    void visibleDraftCanBeStarted() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"draft-scenario\",\"confirmed\":true}")
                .post("/api/runs").then().statusCode(202);
        auth().get("/api/scenarios").then().body("", hasSize(20));
    }
}
