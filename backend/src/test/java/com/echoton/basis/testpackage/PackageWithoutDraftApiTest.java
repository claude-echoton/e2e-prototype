package com.echoton.basis.testpackage;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** API seam test: without {@code draftVisible} the basis only shows and starts released scenarios. */
@QuarkusTest
@TestProfile(PackageWithoutDraftApiTest.WithoutDraft.class)
class PackageWithoutDraftApiTest {

    public static class WithoutDraft implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("basis.config.path", "src/test/resources/config/config-without-draft.yaml");
        }
    }

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "s3cret-basic");
    }

    @Test
    void draftScenariosAreHidden() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("", hasSize(19))
                .body("id", not(hasItem("draft-scenario")))
                .body("[0].status", equalTo("released"));
    }

    @Test
    void hiddenDraftCannotBeStarted() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"draft-scenario\"}")
                .post("/api/runs").then().statusCode(404);
    }

    @Test
    void releasedStaysStartable() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"environment\"}")
                .post("/api/runs").then().statusCode(202);
    }
}
