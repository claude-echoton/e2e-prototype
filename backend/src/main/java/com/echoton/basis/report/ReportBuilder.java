package com.echoton.basis.report;

import com.echoton.basis.run.Run;
import com.echoton.basis.run.RunEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Builds the report ZIP of a run. Texts and the trace archive are masked, {@code storageState} files never get in.
 */
public final class ReportBuilder {

    private static final Set<String> BINARY = Set.of("png", "jpg", "jpeg", "gif", "webp", "webm", "mp4", "ico",
            "woff", "woff2", "ttf", "otf", "zip");

    private final ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    /**
     * @param scenarioTitle {@code null} if the scenario is no longer in the package
     * @param runPath      directory of the run ({@code runs/<id>}), artifacts lie below it in {@code output/}
     */
    public record Input(Run run, String scenarioTitle, String scenarioVersion, List<RunEvent> events,
            Path runPath, Map<String, Object> environment, List<String> secrets) {
    }

    public void build(Input e, OutputStream target) throws IOException {
        Masking masker = new Masking(e.secrets());
        try (ZipOutputStream zip = new ZipOutputStream(target, StandardCharsets.UTF_8)) {
            Set<String> names = new HashSet<>();
            text(zip, names, "report.json", masker.mask(json.writeValueAsString(summary(e))));
            text(zip, names, "steps.txt", masker.mask(steps(e.events())));
            text(zip, names, "logs.txt", masker.mask(logs(e.events())));
            text(zip, names, "environment.json", masker.mask(json.writeValueAsString(e.environment())));
            artifacts(zip, names, e.runPath().resolve("output"), masker);
        }
    }

    private ObjectNode summary(Input e) {
        Run l = e.run();
        ObjectNode n = json.createObjectNode();
        n.put("runId", l.id());
        n.put("scenarioId", l.scenarioId());
        n.put("scenarioTitle", e.scenarioTitle());
        n.put("scenarioVersion", e.scenarioVersion());
        n.put("packageVersion", l.packageVersion());
        n.put("startedBy", l.name());
        n.put("status", l.status().value());
        n.put("errorClass", l.errorClass() == null ? null : l.errorClass().value());
        n.put("errorMessage", l.errorMessage());
        n.put("createdAt", String.valueOf(l.createdAt()));
        n.put("startedAt", l.startedAt() == null ? null : l.startedAt().toString());
        n.put("finishedAt", l.finishedAt() == null ? null : l.finishedAt().toString());
        return n;
    }

    private String steps(List<RunEvent> events) {
        StringBuilder sb = new StringBuilder();
        for (RunEvent ev : events) {
            if (!ev.type().equals("step")) {
                continue;
            }
            JsonNode k = parseJson(ev.data());
            sb.append(ev.time()).append(' ').append(k.path("status").asText()).append(' ')
                    .append(k.path("name").asText());
            if (k.has("durationMs")) {
                sb.append(" (").append(k.get("durationMs").asLong()).append(" ms)");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private String logs(List<RunEvent> events) {
        StringBuilder sb = new StringBuilder();
        for (RunEvent ev : events) {
            if (!ev.type().equals("log")) {
                continue;
            }
            JsonNode k = parseJson(ev.data());
            sb.append(ev.time()).append(" [").append(k.path("source").asText("stdout")).append("] ")
                    .append(k.path("text").asText()).append('\n');
        }
        return sb.toString();
    }

    private JsonNode parseJson(String data) {
        try {
            return json.readTree(data);
        } catch (IOException ex) {
            throw new IllegalStateException("Event not readable: " + ex.getMessage(), ex);
        }
    }

    private void artifacts(ZipOutputStream zip, Set<String> names, Path result, Masking masker)
            throws IOException {
        if (!Files.isDirectory(result)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> s = Files.walk(result)) {
            files = s.filter(p -> Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
        for (Path file : files) {
            String relative = result.relativize(file).toString().replace('\\', '/');
            String name = file.getFileName().toString();
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("storagestate") || lower.contains("storage-state")) {
                continue;
            }
            String flat = relative.replace('/', '_');
            if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
                bytes(zip, names, "screenshots/" + flat, Files.readAllBytes(file));
            } else if (lower.endsWith(".zip") && lower.contains("trace")) {
                bytes(zip, names, "trace/" + flat, maskTrace(Files.readAllBytes(file), masker));
            }
        }
    }

    private byte[] maskTrace(byte[] archive, Masking masker) throws IOException {
        ByteArrayOutputStream bytesOut = new ByteArrayOutputStream();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(archive), StandardCharsets.UTF_8);
                ZipOutputStream out = new ZipOutputStream(bytesOut, StandardCharsets.UTF_8)) {
            Set<String> taken = new HashSet<>();
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                byte[] content = in.readAllBytes();
                String name = masker.mask(entry.getName()).replaceAll("^[/\\\\]+", "").replace("../", "");
                for (int i = 2; !taken.add(name); i++) {
                    name = i + "-" + name;
                }
                out.putNextEntry(new ZipEntry(name));
                out.write(binary(entry.getName()) ? content : masker.mask(content));
                out.closeEntry();
            }
        }
        return bytesOut.toByteArray();
    }

    private static boolean binary(String name) {
        int dot = name.lastIndexOf('.');
        return dot >= 0 && BINARY.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    private void text(ZipOutputStream zip, Set<String> names, String name, String content) throws IOException {
        bytes(zip, names, name, content.getBytes(StandardCharsets.UTF_8));
    }

    private void bytes(ZipOutputStream zip, Set<String> names, String name, byte[] content) throws IOException {
        String unique = name;
        for (int i = 2; !names.add(unique); i++) {
            unique = i + "-" + name;
        }
        zip.putNextEntry(new ZipEntry(unique));
        zip.write(content);
        zip.closeEntry();
    }

    /** All secrets plus the Basic Auth value {@code user:password}. */
    public static List<String> secretsWithBasicAuth(String user, String password, List<String> further) {
        List<String> all = new ArrayList<>(further);
        all.add(password);
        all.add(user + ":" + password);
        return all;
    }
}
