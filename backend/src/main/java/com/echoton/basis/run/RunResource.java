package com.echoton.basis.run;

import com.echoton.basis.testpackage.PackageHolder;
import com.echoton.basis.testpackage.Reversibility;
import com.echoton.basis.testpackage.Scenario;
import com.echoton.basis.testpackage.PrerequisiteCheck;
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
public class RunResource {

    @Inject
    RunOrchestrator orchestrator;
    @Inject
    RunRepository repository;
    @Inject
    RunLogRepository runLog;
    @Inject
    PackageHolder packageHolder;
    @Inject
    ObjectMapper json;
    @Inject
    ReportService reportService;
    @Inject
    PrerequisiteCheck prerequisiteCheck;

    public record StartRequest(String scenarioId, String name, Boolean dataMode, Boolean confirmed) {
    }

    public record Step(String name, String status, String time, Long durationMs) {
    }

    public record Result(String kind, String name, String value) {
    }

    public record RunView(Run run, List<Step> steps, List<Result> results) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response start(StartRequest request) {
        if (request == null || request.scenarioId() == null || request.scenarioId().isBlank()) {
            throw new WebApplicationException("scenarioId fehlt", Response.Status.BAD_REQUEST);
        }
        if (request.name() != null && request.name().strip().length() > 100) {
            throw new WebApplicationException("name ist länger als 100 Zeichen", Response.Status.BAD_REQUEST);
        }
        Scenario scenario = packageHolder.testPackage().scenarios().stream()
                .filter(s -> s.id().equals(request.scenarioId())).filter(packageHolder::visible).findFirst()
                .orElseThrow(() -> new NotFoundException("Szenario '" + request.scenarioId() + "' unbekannt"));
        if (scenario.spec() == null) {
            throw new WebApplicationException("Szenario '" + scenario.id() + "' hat keinen Code (spec im Manifest)",
                    Response.Status.CONFLICT);
        }
        prerequisiteCheck.unavailableReason(scenario).ifPresent(reason -> {
            throw new WebApplicationException("Szenario '" + scenario.id() + "' ist nicht verfügbar: " + reason,
                    Response.Status.CONFLICT);
        });
        if (scenario.reversibility() == Reversibility.NONE && !Boolean.TRUE.equals(request.confirmed())) {
            throw new WebApplicationException("Szenario '" + scenario.id()
                    + "' ist nicht rückbaubar: Der Start verlangt eine Bestätigung (confirmed: true)",
                    Response.Status.CONFLICT);
        }
        boolean dataMode = Boolean.TRUE.equals(request.dataMode());
        if (dataMode && !scenario.dataMode()) {
            throw new WebApplicationException("Szenario '" + scenario.id() + "' unterstützt keinen Daten-Modus",
                    Response.Status.BAD_REQUEST);
        }
        Run run = orchestrator.start(scenario, request.name(), dataMode);
        return Response.accepted(run).location(URI.create("/api/runs/" + run.id())).build();
    }

    /** Latest run per scenario, for status and timestamp in the list. */
    @GET
    @Path("latest")
    @Produces(MediaType.APPLICATION_JSON)
    public List<Run> latest() {
        return repository.latestPerScenario();
    }

    /** History of all runs, newest first; {@code limit} defaults to 100, at most 500. */
    @GET
    @Path("history")
    @Produces(MediaType.APPLICATION_JSON)
    public List<Run> history(@jakarta.ws.rs.QueryParam("limit") Integer limit) {
        return repository.history(Math.max(1, Math.min(limit == null ? 100 : limit, 500)));
    }

    @GET
    @Path("queue")
    @Produces(MediaType.APPLICATION_JSON)
    public RunOrchestrator.RunQueue queue() {
        return orchestrator.queue();
    }

    /** A run that has already finished is a conflict. */
    @POST
    @Path("{id}/abort")
    @Produces(MediaType.APPLICATION_JSON)
    public Response abort(@PathParam("id") String id) {
        Run run = repository.load(id).orElseThrow(NotFoundException::new);
        if (run.status().finished()
                || orchestrator.abort(id) == RunOrchestrator.AbortOutcome.UNKNOWN) {
            throw new WebApplicationException("Lauf ist bereits beendet", Response.Status.CONFLICT);
        }
        return Response.accepted().build();
    }

    @GET
    @Path("{id}")
    @Produces(MediaType.APPLICATION_JSON)
    public RunView read(@PathParam("id") String id) {
        Run run = repository.load(id).orElseThrow(NotFoundException::new);
        List<Step> steps = new ArrayList<>();
        List<Result> results = new ArrayList<>();
        for (RunEvent e : repository.eventsAfter(id, 0)) {
            if (e.type().equals("step")) {
                steps.add(toStep(e));
            } else if (e.type().equals("result")) {
                results.add(toResult(e));
            }
        }
        return new RunView(run, steps, results);
    }

    /** Runs with open undo entries for the hint in the UI. */
    public record OpenUndo(Run run, int open) {
    }

    @GET
    @Path("open-undo")
    @Produces(MediaType.APPLICATION_JSON)
    public List<OpenUndo> openUndo() {
        List<OpenUndo> list = new ArrayList<>();
        runLog.openCountPerRun().forEach((id, count) -> repository.load(id)
                .ifPresent(run -> list.add(new OpenUndo(run, count))));
        return list;
    }

    /**
     * Starts the undo run. Only a finished run with open entries can be reverted, including an aborted or failed one.
     * There is never an automatic undo.
     */
    @POST
    @Path("{id}/undo")
    @Produces(MediaType.APPLICATION_JSON)
    public Response startUndo(@PathParam("id") String id) {
        Run run = repository.load(id).orElseThrow(NotFoundException::new);
        if (run.mode() != RunMode.RUN) {
            throw new WebApplicationException("Ein Undo-Lauf lässt sich nicht zurückbauen", Response.Status.CONFLICT);
        }
        if (!run.status().finished()) {
            throw new WebApplicationException("Der Lauf ist noch nicht beendet", Response.Status.CONFLICT);
        }
        if (runLog.openEntries(id).isEmpty()) {
            throw new WebApplicationException("Keine offenen Undo-Einträge", Response.Status.CONFLICT);
        }
        Run undo = orchestrator.startUndo(run).orElseThrow(
                () -> new WebApplicationException("Für diesen Lauf ist schon ein Undo eingereiht", Response.Status.CONFLICT));
        return Response.accepted(undo).location(URI.create("/api/runs/" + undo.id())).build();
    }

    /** Deliberately discards the open entries of a run: the hint disappears, the objects remain in the environment. */
    @POST
    @Path("{id}/undo/discard")
    @Produces(MediaType.APPLICATION_JSON)
    public Response discardUndo(@PathParam("id") String id) {
        Run run = repository.load(id).orElseThrow(NotFoundException::new);
        if (run.mode() != RunMode.RUN || !run.status().finished()) {
            throw new WebApplicationException("Nur ein beendeter Lauf lässt sich verwerfen", Response.Status.CONFLICT);
        }
        if (orchestrator.undoActive(id)) {
            throw new WebApplicationException("Ein Undo für diesen Lauf ist eingereiht oder aktiv", Response.Status.CONFLICT);
        }
        int discarded = runLog.discard(id, java.time.Instant.now());
        if (discarded == 0) {
            throw new WebApplicationException("Keine offenen Undo-Einträge", Response.Status.CONFLICT);
        }
        return Response.ok(java.util.Map.of("discarded", discarded)).build();
    }

    @GET
    @Path("{id}/run-log")
    @Produces(MediaType.APPLICATION_JSON)
    public List<UndoEntry> runLogEntries(@PathParam("id") String id) {
        repository.load(id).orElseThrow(NotFoundException::new);
        return runLog.load(id);
    }

    /** Report ZIP of a failed run for analysis, secrets are masked. */
    @GET
    @Path("{id}/report")
    @Produces("application/zip")
    public Response report(@PathParam("id") String id) {
        Run run = repository.load(id).orElseThrow(NotFoundException::new);
        if (run.status() != RunStatus.FAILED) {
            throw new WebApplicationException("Einen Report gibt es nur für fehlgeschlagene Läufe",
                    Response.Status.CONFLICT);
        }
        StreamingOutput zip = target -> reportService.write(run, target);
        return Response.ok(zip)
                .header("Content-Disposition", "attachment; filename=\"report-"
                        + (run.scenarioId() + "-" + run.id()).replaceAll("[^A-Za-z0-9._-]", "_") + ".zip\"")
                .build();
    }

    /** Live progress: first the events so far, then new ones, until the run reaches a final status. */
    @GET
    @Path("{id}/events")
    @Produces(MediaType.SERVER_SENT_EVENTS)
    public Multi<OutboundSseEvent> events(@PathParam("id") String id, @Context Sse sse) {
        if (repository.load(id).isEmpty()) {
            throw new NotFoundException();
        }
        AtomicInteger lastNr = new AtomicInteger();
        AtomicBoolean done = new AtomicBoolean();
        return Multi.createFrom().ticks().every(Duration.ofMillis(150))
                .onOverflow().drop()
                .select().first(tick -> !done.get())
                .emitOn(Infrastructure.getDefaultWorkerPool())
                .onItem().transformToMultiAndConcatenate(tick -> {
                    List<RunEvent> fresh = repository.eventsAfter(id, lastNr.get());
                    if (!fresh.isEmpty()) {
                        lastNr.set(fresh.get(fresh.size() - 1).nr());
                        done.set(fresh.stream().anyMatch(this::isFinalStatus));
                    }
                    return Multi.createFrom().iterable(fresh);
                })
                .onItem().transform(e -> sse.newEventBuilder().name(e.type()).id(String.valueOf(e.nr()))
                        .mediaType(MediaType.APPLICATION_JSON_TYPE).data(e.data()).build());
    }

    private boolean isFinalStatus(RunEvent e) {
        if (!e.type().equals("status")) {
            return false;
        }
        try {
            return RunStatus.from(json.readTree(e.data()).path("status").asText()).finished();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Result toResult(RunEvent e) {
        try {
            JsonNode k = json.readTree(e.data());
            return new Result(k.path("kind").asText(), k.path("name").asText(), k.path("value").asText());
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Step toStep(RunEvent e) {
        try {
            JsonNode k = json.readTree(e.data());
            return new Step(k.path("name").asText(), k.path("status").asText(), e.time().toString(),
                    k.has("durationMs") ? k.get("durationMs").asLong() : null);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
