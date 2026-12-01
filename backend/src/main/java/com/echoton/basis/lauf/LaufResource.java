package com.echoton.basis.lauf;

import com.echoton.basis.paket.PaketHolder;
import com.echoton.basis.paket.Reversibilitaet;
import com.echoton.basis.paket.Szenario;
import com.echoton.basis.paket.Voraussetzungspruefung;
import com.echoton.basis.report.ReportService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.Sse;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@Path("/api/runs")
public class LaufResource {

    @Inject
    LaufOrchestrator orchestrator;
    @Inject
    LaufRepository repository;
    @Inject
    ProtokollRepository protokoll;
    @Inject
    PaketHolder paketHolder;
    @Inject
    ObjectMapper json;
    @Inject
    ReportService reportService;
    @Inject
    Voraussetzungspruefung pruefung;

    public record StartAnfrage(String scenarioId, String name, Boolean dataMode, Boolean confirmed) {
    }

    public record Schritt(String name, String status, String time, Long durationMs) {
    }

    public record Ergebnis(String kind, String name, String value) {
    }

    public record LaufAnsicht(Lauf run, List<Schritt> steps, List<Ergebnis> results) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response starten(StartAnfrage anfrage) {
        if (anfrage == null || anfrage.scenarioId() == null || anfrage.scenarioId().isBlank()) {
            throw new WebApplicationException("scenarioId fehlt", Response.Status.BAD_REQUEST);
        }
        if (anfrage.name() != null && anfrage.name().strip().length() > 100) {
            throw new WebApplicationException("name ist länger als 100 Zeichen", Response.Status.BAD_REQUEST);
        }
        Szenario szenario = paketHolder.paket().szenarien().stream()
                .filter(s -> s.id().equals(anfrage.scenarioId())).filter(paketHolder::sichtbar).findFirst()
                .orElseThrow(() -> new NotFoundException("Szenario '" + anfrage.scenarioId() + "' unbekannt"));
        if (szenario.spec() == null) {
            throw new WebApplicationException("Szenario '" + szenario.id() + "' hat keinen Code (spec im Manifest)",
                    Response.Status.CONFLICT);
        }
        pruefung.nichtVerfuegbar(szenario).ifPresent(grund -> {
            throw new WebApplicationException("Szenario '" + szenario.id() + "' ist nicht verfügbar: " + grund,
                    Response.Status.CONFLICT);
        });
        if (szenario.reversibility() == Reversibilitaet.NICHT_MOEGLICH && !Boolean.TRUE.equals(anfrage.confirmed())) {
            throw new WebApplicationException("Szenario '" + szenario.id()
                    + "' ist nicht rückbaubar: Der Start verlangt eine Bestätigung (confirmed: true)",
                    Response.Status.CONFLICT);
        }
        boolean datenModus = Boolean.TRUE.equals(anfrage.dataMode());
        if (datenModus && !szenario.dataMode()) {
            throw new WebApplicationException("Szenario '" + szenario.id() + "' unterstützt keinen Daten-Modus",
                    Response.Status.BAD_REQUEST);
        }
        Lauf lauf = orchestrator.starten(szenario, anfrage.name(), datenModus);
        return Response.accepted(lauf).location(URI.create("/api/runs/" + lauf.id())).build();
    }

    /** Je Szenario der letzte Lauf, für Status und Zeitpunkt in der Liste. */
    @GET
    @Path("latest")
    @Produces(MediaType.APPLICATION_JSON)
    public List<Lauf> letzte() {
        return repository.letzteJeSzenario();
    }

    /** Historie aller Läufe, neueste zuerst; {@code limit} Default 100, höchstens 500. */
    @GET
    @Path("history")
    @Produces(MediaType.APPLICATION_JSON)
    public List<Lauf> historie(@jakarta.ws.rs.QueryParam("limit") Integer limit) {
        return repository.historie(Math.max(1, Math.min(limit == null ? 100 : limit, 500)));
    }

    @GET
    @Path("queue")
    @Produces(MediaType.APPLICATION_JSON)
    public LaufOrchestrator.Warteschlange warteschlange() {
        return orchestrator.warteschlange();
    }

    /** Ein bereits beendeter Lauf ist ein Konflikt. */
    @POST
    @Path("{id}/abort")
    @Produces(MediaType.APPLICATION_JSON)
    public Response abbrechen(@PathParam("id") String id) {
        Lauf lauf = repository.laden(id).orElseThrow(NotFoundException::new);
        if (lauf.status().beendet()
                || orchestrator.abbrechen(id) == LaufOrchestrator.Abbruch.UNBEKANNT) {
            throw new WebApplicationException("Lauf ist bereits beendet", Response.Status.CONFLICT);
        }
        return Response.accepted().build();
    }

    @GET
    @Path("{id}")
    @Produces(MediaType.APPLICATION_JSON)
    public LaufAnsicht lesen(@PathParam("id") String id) {
        Lauf lauf = repository.laden(id).orElseThrow(NotFoundException::new);
        List<Schritt> schritte = new ArrayList<>();
        List<Ergebnis> ergebnisse = new ArrayList<>();
        for (LaufEreignis e : repository.ereignisseNach(id, 0)) {
            if (e.typ().equals("step")) {
                schritte.add(schritt(e));
            } else if (e.typ().equals("result")) {
                ergebnisse.add(ergebnis(e));
            }
        }
        return new LaufAnsicht(lauf, schritte, ergebnisse);
    }

    /** Läufe mit offenen Undo-Einträgen für den Hinweis in der UI. */
    public record OffenerUndo(Lauf run, int open) {
    }

    @GET
    @Path("open-undo")
    @Produces(MediaType.APPLICATION_JSON)
    public List<OffenerUndo> offeneUndo() {
        List<OffenerUndo> liste = new ArrayList<>();
        protokoll.offeneJeLauf().forEach((id, anzahl) -> repository.laden(id)
                .ifPresent(lauf -> liste.add(new OffenerUndo(lauf, anzahl))));
        return liste;
    }

    /**
     * Startet den Undo-Lauf. Nur ein beendeter Lauf mit offenen Einträgen lässt sich zurückbauen, auch ein
     * abgebrochener oder fehlgeschlagener. Ein automatisches Undo gibt es nie.
     */
    @POST
    @Path("{id}/undo")
    @Produces(MediaType.APPLICATION_JSON)
    public Response undoStarten(@PathParam("id") String id) {
        Lauf lauf = repository.laden(id).orElseThrow(NotFoundException::new);
        if (lauf.mode() != LaufModus.LAUF) {
            throw new WebApplicationException("Ein Undo-Lauf lässt sich nicht zurückbauen", Response.Status.CONFLICT);
        }
        if (!lauf.status().beendet()) {
            throw new WebApplicationException("Der Lauf ist noch nicht beendet", Response.Status.CONFLICT);
        }
        if (protokoll.offene(id).isEmpty()) {
            throw new WebApplicationException("Keine offenen Undo-Einträge", Response.Status.CONFLICT);
        }
        Lauf undo = orchestrator.undoStarten(lauf).orElseThrow(
                () -> new WebApplicationException("Für diesen Lauf ist schon ein Undo eingereiht", Response.Status.CONFLICT));
        return Response.accepted(undo).location(URI.create("/api/runs/" + undo.id())).build();
    }

    /** Verwirft die offenen Einträge eines Laufs bewusst: Der Hinweis verschwindet, die Objekte bleiben in der Umgebung. */
    @POST
    @Path("{id}/undo/discard")
    @Produces(MediaType.APPLICATION_JSON)
    public Response undoVerwerfen(@PathParam("id") String id) {
        Lauf lauf = repository.laden(id).orElseThrow(NotFoundException::new);
        if (lauf.mode() != LaufModus.LAUF || !lauf.status().beendet()) {
            throw new WebApplicationException("Nur ein beendeter Lauf lässt sich verwerfen", Response.Status.CONFLICT);
        }
        if (orchestrator.undoLaeuft(id)) {
            throw new WebApplicationException("Ein Undo für diesen Lauf ist eingereiht oder aktiv", Response.Status.CONFLICT);
        }
        int verworfen = protokoll.verwerfen(id, java.time.Instant.now());
        if (verworfen == 0) {
            throw new WebApplicationException("Keine offenen Undo-Einträge", Response.Status.CONFLICT);
        }
        return Response.ok(java.util.Map.of("discarded", verworfen)).build();
    }

    @GET
    @Path("{id}/run-log")
    @Produces(MediaType.APPLICATION_JSON)
    public List<UndoEintrag> protokoll(@PathParam("id") String id) {
        repository.laden(id).orElseThrow(NotFoundException::new);
        return protokoll.laden(id);
    }

    /** Report-ZIP eines fehlgeschlagenen Laufs zur Analyse, Secrets sind maskiert. */
    @GET
    @Path("{id}/report")
    @Produces("application/zip")
    public Response report(@PathParam("id") String id) {
        Lauf lauf = repository.laden(id).orElseThrow(NotFoundException::new);
        if (lauf.status() != LaufStatus.FEHLGESCHLAGEN) {
            throw new WebApplicationException("Einen Report gibt es nur für fehlgeschlagene Läufe",
                    Response.Status.CONFLICT);
        }
        StreamingOutput zip = ziel -> reportService.schreiben(lauf, ziel);
        return Response.ok(zip)
                .header("Content-Disposition", "attachment; filename=\"report-"
                        + (lauf.scenarioId() + "-" + lauf.id()).replaceAll("[^A-Za-z0-9._-]", "_") + ".zip\"")
                .build();
    }

    /** Live-Fortschritt: erst die bisherigen Ereignisse, dann neue, bis der Lauf einen Endstatus hat. */
    @GET
    @Path("{id}/events")
    @Produces(MediaType.SERVER_SENT_EVENTS)
    public Multi<OutboundSseEvent> ereignisse(@PathParam("id") String id, @Context Sse sse) {
        if (repository.laden(id).isEmpty()) {
            throw new NotFoundException();
        }
        AtomicInteger zuletzt = new AtomicInteger();
        AtomicBoolean fertig = new AtomicBoolean();
        return Multi.createFrom().ticks().every(Duration.ofMillis(150))
                .onOverflow().drop()
                .select().first(tick -> !fertig.get())
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .onItem().transformToMultiAndConcatenate(tick -> {
                    List<LaufEreignis> neu = repository.ereignisseNach(id, zuletzt.get());
                    if (!neu.isEmpty()) {
                        zuletzt.set(neu.get(neu.size() - 1).nr());
                        fertig.set(neu.stream().anyMatch(this::endstatus));
                    }
                    return Multi.createFrom().iterable(neu);
                })
                .onItem().transform(e -> sse.newEventBuilder().name(e.typ()).id(String.valueOf(e.nr()))
                        .mediaType(MediaType.APPLICATION_JSON_TYPE).data(e.daten()).build());
    }

    private boolean endstatus(LaufEreignis e) {
        if (!e.typ().equals("status")) {
            return false;
        }
        try {
            return LaufStatus.von(json.readTree(e.daten()).path("status").asText()).beendet();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Ergebnis ergebnis(LaufEreignis e) {
        try {
            JsonNode k = json.readTree(e.daten());
            return new Ergebnis(k.path("kind").asText(), k.path("name").asText(), k.path("value").asText());
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Schritt schritt(LaufEreignis e) {
        try {
            JsonNode k = json.readTree(e.daten());
            return new Schritt(k.path("name").asText(), k.path("status").asText(), e.zeit().toString(),
                    k.has("durationMs") ? k.get("durationMs").asLong() : null);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
