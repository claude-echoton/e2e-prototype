package com.echoton.basis.testpackage;

import com.echoton.basis.config.Config;
import com.echoton.basis.run.RunLogRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Loads the test package at startup. A package that is invalid or incompatible with the runtime aborts startup with a
 * clear message. If an undo handler referenced by open run logs is missing, startup warns in the log.
 */
@ApplicationScoped
public class PackageHolder {

    private static final Logger LOG = Logger.getLogger(PackageHolder.class);

    @ConfigProperty(name = "basis.package.directory")
    String directory;

    /** package.json of the runtime library, the only source of the runtime version. */
    @ConfigProperty(name = "basis.runtime.package-json")
    String runtimePackageJson;

    @Inject
    Config config;

    @Inject
    RunLogRepository runLog;

    @Inject
    ObjectMapper json;

    private volatile TestPackage testPackage;
    private volatile String runtimeVersion;

    void onStart(@Observes StartupEvent event) {
        runtimeVersion = readRuntimeVersion(Path.of(runtimePackageJson));
        try {
            testPackage = new PackageLoader().load(Path.of(directory), runtimeVersion);
        } catch (InvalidPackageException e) {
            LOG.error(e.getMessage());
            throw e;
        }
        LOG.infof("Test package loaded: %s %s (runtime %s), %d scenarios", testPackage.name(), testPackage.version(), runtimeVersion,
                testPackage.scenarios().size());
        try {
            undoWarnings().forEach(w -> LOG.warn("Package update: " + w));
        } catch (RuntimeException e) {
            LOG.warn("Undo handlers could not be checked: " + e.getMessage());
        }
    }

    private String readRuntimeVersion(Path file) {
        try {
            JsonNode version = json.readTree(file.toFile()).path("version");
            String text = version.asText("");
            VersionRange.Version.parse(text);
            return text;
        } catch (IOException | IllegalArgumentException e) {
            throw new InvalidPackageException("Runtime-Version nicht lesbar aus " + file.toAbsolutePath() + ": " + e.getMessage(), e);
        }
    }

    public TestPackage testPackage() {
        return testPackage;
    }

    public String runtimeVersion() {
        return runtimeVersion;
    }

    /** Scenarios the UI shows: released, and draft only with {@code draftVisible}. */
    public List<Scenario> visibleScenarios() {
        return testPackage.scenarios().stream().filter(this::visible).toList();
    }

    public boolean visible(Scenario scenario) {
        return scenario.status() == ReleaseStatus.RELEASED || config.draftVisible();
    }

    /** Warnings about undo handlers that open run logs need but the package no longer contains. */
    public List<String> undoWarnings() {
        return UndoHandlerCheck.warnings(Path.of(directory), runLog.openHandlers());
    }
}
