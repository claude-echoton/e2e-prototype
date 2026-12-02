package com.echoton.basis.report;

import com.echoton.basis.config.Config;
import com.echoton.basis.run.Run;
import com.echoton.basis.run.RunEvents;
import com.echoton.basis.testpackage.PackageHolder;
import com.echoton.basis.testpackage.Scenario;
import com.echoton.basis.testpackage.TextVersion;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Assembles the inputs for the {@link ReportBuilder} from run, package and configuration. */
@ApplicationScoped
public class ReportService {

    @Inject
    RunEvents events;
    @Inject
    PackageHolder packageHolder;
    @Inject
    Config config;

    @ConfigProperty(name = "basis.data.path")
    String dataPath;

    public void write(Run run, OutputStream target) throws IOException {
        Scenario scenario = packageHolder.testPackage().scenarios().stream()
                .filter(s -> s.id().equals(run.scenarioId())).findFirst().orElse(null);
        RunEvents.Projection projection = events.project(run.id());
        new ReportBuilder().build(new ReportBuilder.Input(run,
                scenario == null ? null : scenario.title(),
                run.scenarioVersion() != null ? run.scenarioVersion()
                        : scenario == null ? null : TextVersion.shortHash(scenario.text()),
                projection.steps(),
                projection.logs(),
                Path.of(dataPath, "runs", run.id()),
                environment(),
                secrets()), target);
    }

    private List<String> secrets() {
        List<String> all = new ArrayList<>();
        for (Config.Persona p : config.personas()) {
            all.add(p.password());
        }
        return ReportBuilder.secretsWithBasicAuth(config.basicAuth().user(),
                config.basicAuth().password(), all);
    }

    private Map<String, Object> environment() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("generatedAt", Instant.now().toString());
        m.put("packageName", packageHolder.testPackage().name());
        m.put("packageVersion", packageHolder.testPackage().version());
        m.put("appUrl", config.appUrl().toString());
        m.put("idpUrl", config.idpUrl().toString());
        m.put("personas", config.personas().stream().map(Config.Persona::name).toList());
        m.put("scenarioTimeLimitMinutes", config.scenarioTimeLimitMinutes());
        m.put("recordArtifacts", config.recordArtifacts());
        m.put("java", System.getProperty("java.version"));
        m.put("operatingSystem", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
        return m;
    }
}
