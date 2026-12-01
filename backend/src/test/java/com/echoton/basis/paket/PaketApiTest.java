package com.echoton.basis.paket;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;

import com.echoton.basis.lauf.Lauf;
import com.echoton.basis.lauf.LaufRepository;
import com.echoton.basis.lauf.LaufStatus;
import com.echoton.basis.lauf.ProtokollRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** API-Seam-Test für Paketverwaltung und Update-Hinweise bei sichtbaren Drafts (Test-Konfiguration). */
@QuarkusTest
class PaketApiTest {

    @Inject
    LaufRepository laeufe;
    @Inject
    ProtokollRepository protokoll;
    @Inject
    ObjectMapper json;

    private static io.restassured.specification.RequestSpecification auth() {
        return given().auth().preemptive().basic("tester", "geheim-basic");
    }

    @Test
    void paketVerlangtZugang() {
        given().when().get("/api/package").then().statusCode(401);
    }

    @Test
    void paketLiefertVersionenUndRuntime() {
        auth().get("/api/package").then().statusCode(200)
                .body("name", equalTo("testpaket"))
                .body("version", equalTo("1.2.3"))
                .body("runtime", equalTo(">=0.1.0 <1.0.0"))
                .body("runtimeVersion", equalTo("0.1.0"));
    }

    @Test
    void draftIstMitDerKonfigurationSichtbar() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("find { it.id == 'entwurf' }.status", equalTo("draft"))
                .body("find { it.id == 'antrag-anlegen' }.status", equalTo("released"));
    }

    @Test
    void veralteterCodeIstGekennzeichnet() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("find { it.id == 'antrag-anlegen' }.outdated", equalTo(false))
                .body("find { it.id == 'antrag-genehmigen' }.outdated", equalTo(true))
                .body("find { it.id == 'umgebung' }.outdated", equalTo(false));
    }

    @Test
    void textHashBleibtImmerNichtImJson() {
        auth().get("/api/scenarios").then().statusCode(200)
                .body("[0].textHash", org.hamcrest.Matchers.nullValue());
    }

    @Test
    void entfernterHandlerOffenerProtokolleWarnt() throws Exception {
        String id = UUID.randomUUID().toString();
        laeufe.anlegen(new Lauf(id, "antrag-anlegen", "abc", "1.2.3", null, false, LaufStatus.WARTEND, null, null,
                Instant.now(), null, null));
        protokoll.anhaengen(id, "antrag", "1", "undo/weg-aus-paket.ts", json.createObjectNode(), Instant.now());
        protokoll.anhaengen(id, "antrag", "2", "undo/vorhanden.ts", json.createObjectNode(), Instant.now());
        try {
            auth().get("/api/package").then().statusCode(200)
                    .body("warnings", hasItem(containsString("'undo/weg-aus-paket.ts' fehlt im Paket")))
                    .body("warnings", not(hasItem(containsString("undo/vorhanden.ts"))));
        } finally {
            protokoll.verwerfen(id, Instant.now());
        }
        auth().get("/api/package").then().statusCode(200)
                .body("warnings", not(hasItem(containsString("undo/weg-aus-paket.ts"))));
    }

    @Test
    void draftLaesstSichtbarStarten() {
        auth().contentType(ContentType.JSON).body("{\"scenarioId\":\"entwurf\",\"confirmed\":true}")
                .post("/api/runs").then().statusCode(202);
        auth().get("/api/scenarios").then().body("", hasSize(20));
    }
}
