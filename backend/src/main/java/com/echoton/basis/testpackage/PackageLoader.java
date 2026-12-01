package com.echoton.basis.testpackage;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads the manifest of a test package together with the scenario texts. */
public class PackageLoader {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * Reads and checks the package. If {@code runtimeVersion} is not within the manifest's {@code runtime} range, the
     * package is rejected.
     */
    public TestPackage load(Path directory, String runtimeVersion) {
        Path manifestFile = directory.resolve("manifest.yaml");
        if (!Files.isRegularFile(manifestFile)) {
            throw new InvalidPackageException("Testpaket ungültig: manifest.yaml fehlt in " + directory.toAbsolutePath());
        }
        JsonNode manifest = readManifest(manifestFile);
        String name = requiredText(manifest.path("package"), "name", "package.name");
        String version = requiredText(manifest.path("package"), "version", "package.version");
        String runtime = checkRuntime(requiredText(manifest, "runtime", "runtime"), runtimeVersion);
        JsonNode scenariosNode = manifest.path("scenarios");
        if (!scenariosNode.isArray()) {
            throw new InvalidPackageException("Manifest ungültig: 'scenarios' muss eine Liste sein");
        }
        List<Scenario> scenarios = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        int index = 0;
        for (JsonNode node : scenariosNode) {
            String location = "scenarios[" + index++ + "]";
            String id = requiredText(node, "id", location + ".id");
            if (!ids.add(id)) {
                throw new InvalidPackageException("Manifest ungültig: Szenario-ID '" + id + "' kommt doppelt vor");
            }
            location = "Szenario '" + id + "'";
            String title = requiredText(node, "title", location + ": title");
            List<String> path = textList(node.path("path"), location + ": path", true);
            List<String> tags = textList(node.path("tags"), location + ": tags", false);
            String textPath = requiredText(node, "text", location + ": text");
            String spec = node.path("spec").isMissingNode() ? null : requiredText(node, "spec", location + ": spec");
            if (spec != null) {
                packageFile(directory, spec, "Code-Datei", location);
            }
            Integer timeLimit = timeLimitMinutes(node.path("timeLimitMinutes"), location);
            boolean dataMode = dataMode(node.path("dataMode"), location);
            ReleaseStatus status = releaseStatus(node.path("status"), location);
            String text = readScenarioText(directory, textPath, location);
            String textHash = textHash(node.path("textHash"), location);
            boolean outdated = textHash != null && !TextVersion.hash(text).startsWith(textHash);
            scenarios.add(new Scenario(id, title, path, tags, text, spec, timeLimit, dataMode,
                    reversibility(node.path("reversibility"), location),
                    prerequisites(node.path("prerequisites"), location), status, textHash, outdated));
        }
        return new TestPackage(name, version, runtime, List.copyOf(scenarios));
    }

    private String checkRuntime(String range, String runtimeVersion) {
        VersionRange allowed;
        try {
            allowed = VersionRange.parse(range);
        } catch (IllegalArgumentException e) {
            throw new InvalidPackageException("Manifest ungültig: 'runtime' ist keine lesbare Versionsspanne ('" + range + "'): "
                    + e.getMessage());
        }
        if (!allowed.allowed(VersionRange.Version.parse(runtimeVersion))) {
            throw new InvalidPackageException("Testpaket inkompatibel: verlangt Runtime '" + range + "', die Basis liefert "
                    + runtimeVersion + ". Ein Paket für diese Runtime-Version bauen oder die Basis passend wählen.");
        }
        return range;
    }

    private ReleaseStatus releaseStatus(JsonNode node, String location) {
        if (node.isMissingNode() || node.isNull()) {
            return ReleaseStatus.RELEASED;
        }
        ReleaseStatus status = node.isTextual() ? ReleaseStatus.from(node.asText()) : null;
        if (status == null) {
            throw new InvalidPackageException("Manifest ungültig: " + location + ": status muss 'released' oder 'draft' sein");
        }
        return status;
    }

    /** Short hash (12 characters) or full SHA-256 in hex, lowercase. */
    private String textHash(JsonNode node, String location) {
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.isTextual() ? node.asText().strip().toLowerCase(java.util.Locale.ROOT) : "";
        if (!value.matches("[0-9a-f]{12,64}")) {
            throw new InvalidPackageException("Manifest ungültig: " + location
                    + ": textHash muss ein Hex-Hash des Szenariotexts sein (12 bis 64 Zeichen, in Anführungszeichen)");
        }
        return value;
    }

    private Reversibility reversibility(JsonNode node, String location) {
        if (node.isMissingNode() || node.isNull()) {
            return Reversibility.NONE;
        }
        Reversibility value = node.isTextual() ? Reversibility.from(node.asText()) : null;
        if (value == null) {
            throw new InvalidPackageException("Manifest ungültig: " + location
                    + ": reversibility muss full, partial oder none sein");
        }
        return value;
    }

    private Prerequisites prerequisites(JsonNode node, String location) {
        if (node.isMissingNode() || node.isNull()) {
            return Prerequisites.NONE;
        }
        if (!node.isObject()) {
            throw new InvalidPackageException("Manifest ungültig: " + location + ": prerequisites muss eine Map sein");
        }
        JsonNode database = node.path("database");
        if (!database.isMissingNode() && !database.isNull() && !database.isBoolean()) {
            throw new InvalidPackageException("Manifest ungültig: " + location + ": prerequisites.database muss true oder false sein");
        }
        return new Prerequisites(textList(node.path("personas"), location + ": prerequisites.personas", false),
                textList(node.path("masterData"), location + ": prerequisites.masterData", false),
                database.asBoolean(false));
    }

    private boolean dataMode(JsonNode node, String location) {
        if (node.isMissingNode() || node.isNull()) {
            return true;
        }
        if (!node.isBoolean()) {
            throw new InvalidPackageException("Manifest ungültig: " + location + ": dataMode muss true oder false sein");
        }
        return node.asBoolean();
    }

    private Integer timeLimitMinutes(JsonNode node, String location) {
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (!node.isInt() || node.asInt() < 1) {
            throw new InvalidPackageException("Manifest ungültig: " + location + ": timeLimitMinutes muss eine ganze Zahl ab 1 sein");
        }
        return node.asInt();
    }

    private JsonNode readManifest(Path file) {
        try {
            JsonNode node = YAML.readTree(Files.readString(file, StandardCharsets.UTF_8));
            if (node == null || !node.isObject()) {
                throw new InvalidPackageException("Manifest ungültig: " + file + " ist leer oder keine YAML-Map");
            }
            return node;
        } catch (IOException e) {
            throw new InvalidPackageException("Manifest ungültig: " + file + " nicht lesbar: " + e.getMessage(), e);
        }
    }

    private String requiredText(JsonNode parent, String field, String description) {
        JsonNode value = parent.path(field);
        if (!value.isValueNode() || value.isNull() || value.asText().isBlank()) {
            throw new InvalidPackageException("Manifest ungültig: Pflichtfeld '" + description + "' fehlt oder ist leer");
        }
        return value.asText();
    }

    private List<String> textList(JsonNode node, String description, boolean required) {
        if (node.isMissingNode() || node.isNull()) {
            if (required) {
                throw new InvalidPackageException("Manifest ungültig: Pflichtfeld '" + description + "' fehlt");
            }
            return List.of();
        }
        if (!node.isArray()) {
            throw new InvalidPackageException("Manifest ungültig: '" + description + "' muss eine Liste sein");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode entry : node) {
            if (!entry.isValueNode() || entry.isNull() || entry.asText().isBlank()) {
                throw new InvalidPackageException("Manifest ungültig: '" + description + "' enthält einen leeren Eintrag");
            }
            values.add(entry.asText());
        }
        if (required && values.isEmpty()) {
            throw new InvalidPackageException("Manifest ungültig: '" + description + "' darf nicht leer sein");
        }
        return List.copyOf(values);
    }

    private String readScenarioText(Path directory, String textPath, String location) {
        Path file = packageFile(directory, textPath, "Textdatei", location);
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new InvalidPackageException("Manifest ungültig: " + location + ": Textdatei '" + textPath
                    + "' nicht lesbar: " + e.getMessage(), e);
        }
    }

    private Path packageFile(Path directory, String path, String kind, String location) {
        Path base = directory.toAbsolutePath().normalize();
        Path file = base.resolve(path).normalize();
        if (!file.startsWith(base)) {
            throw new InvalidPackageException("Manifest ungültig: " + location + ": " + kind + " '" + path
                    + "' liegt außerhalb des Pakets");
        }
        if (!Files.isRegularFile(file)) {
            throw new InvalidPackageException("Manifest ungültig: " + location + ": " + kind + " '" + path + "' nicht gefunden");
        }
        return file;
    }
}
