package com.echoton.basis.paket;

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

/** API-Seam-Test: Ohne {@code draftSichtbar} zeigt und startet die Basis nur released-Szenarien. */
@QuarkusTest
@TestProfile(PaketOhneDraftApiTest.OhneDraft.class)
class PaketOhneDraftApiTest {

    public static class OhneDraft implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("basis.config.path", "src/test/resources/konfiguration/config-ohne-draft.yaml");
        }
    }

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "geheim-basic");
    }

    @Test
    void draftSzenarienSindVerborgen() {
        auth().get("/api/szenarien").then().statusCode(200)
                .body("", hasSize(12))
                .body("id", not(hasItem("entwurf")))
                .body("[0].status", equalTo("released"));
    }

    @Test
    void verborgenesDraftLaesstSichNichtStarten() {
        auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"entwurf\"}")
                .post("/api/laeufe").then().statusCode(404);
    }

    @Test
    void releasedBleibtStartbar() {
        auth().contentType(ContentType.JSON).body("{\"szenarioId\":\"umgebung\"}")
                .post("/api/laeufe").then().statusCode(202);
    }
}
