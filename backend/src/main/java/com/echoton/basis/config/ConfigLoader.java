package com.echoton.basis.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads and validates the YAML configuration. Collects all violations in one {@link ConfigException}. */
public final class ConfigLoader {

    private static final int DEFAULT_RETENTION_DAYS = 30;
    private static final int DEFAULT_TIME_LIMIT_MINUTES = 10;
    private static final Set<String> TOP_LEVEL = Set.of(
            "appUrl", "idpUrl", "allowlist", "basicAuth", "personas", "retentionDays",
            "scenarioTimeLimitMinutes", "draftVisible", "recordArtifacts", "supportEmail", "masterData",
            "databaseAccess");

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    private ConfigLoader() {
    }

    public static Config load(Path file, SecretSource secrets) {
        if (!Files.isRegularFile(file)) {
            throw new ConfigException(List.of("Konfigurationsdatei nicht gefunden: " + file));
        }
        String yaml;
        try {
            yaml = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ConfigException(List.of("Konfigurationsdatei nicht lesbar: " + file));
        }
        return parse(yaml, secrets);
    }

    public static Config parse(String yaml, SecretSource secrets) {
        JsonNode root;
        try {
            root = YAML.readTree(yaml);
        } catch (com.fasterxml.jackson.core.JacksonException e) {
            throw new ConfigException(List.of("YAML nicht lesbar: " + e.getOriginalMessage()));
        }
        if (root == null || !root.isObject()) {
            throw new ConfigException(List.of("Die Konfiguration muss ein YAML-Objekt sein"));
        }

        List<String> errors = new ArrayList<>();
        root.fieldNames().forEachRemaining(name -> {
            if (!TOP_LEVEL.contains(name)) {
                errors.add("Unbekannter Schlüssel '" + name + "'");
            }
        });

        URI appUrl = url(root, "appUrl", errors);
        URI idpUrl = url(root, "idpUrl", errors);
        List<URI> allowlist = allowlist(root, errors);
        if (appUrl != null && !allowed(appUrl, allowlist)) {
            errors.add("appUrl " + appUrl + " steht nicht in der Allowlist");
        }
        if (idpUrl != null && !allowed(idpUrl, allowlist)) {
            errors.add("idpUrl " + idpUrl + " steht nicht in der Allowlist");
        }
        Config.BasicAuth basicAuth = basicAuth(root, secrets, errors);
        List<Config.Persona> personas = personas(root, secrets, errors);
        int retention = integer(root, "retentionDays", DEFAULT_RETENTION_DAYS, errors);
        int timeLimit = integer(root, "scenarioTimeLimitMinutes", DEFAULT_TIME_LIMIT_MINUTES, errors);
        boolean draft = booleanValue(root, "draftVisible", false, errors);
        boolean artifacts = booleanValue(root, "recordArtifacts", true, errors);
        String supportEmail = supportEmail(root, errors);
        List<String> masterData = masterData(root, errors);
        boolean databaseAccess = booleanValue(root, "databaseAccess", false, errors);

        if (!errors.isEmpty()) {
            throw new ConfigException(errors);
        }
        return new Config(appUrl, idpUrl, allowlist, basicAuth, personas, retention, timeLimit, draft,
                artifacts, supportEmail, masterData, databaseAccess);
    }

    /** A URL is allowed if scheme, host and port match an entry and the path lies below it. */
    static boolean allowed(URI url, List<URI> allowlist) {
        return allowlist.stream().anyMatch(entry -> entryMatches(url, entry));
    }

    private static boolean entryMatches(URI url, URI entry) {
        if (!entry.getScheme().equalsIgnoreCase(url.getScheme())
                || !entry.getHost().equalsIgnoreCase(url.getHost())
                || port(entry) != port(url)) {
            return false;
        }
        String base = entry.getPath() == null ? "" : entry.getPath();
        if (base.isEmpty() || base.equals("/")) {
            return true;
        }
        String baseWithoutTrailingSlash = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        String path = url.getPath() == null ? "" : url.getPath();
        return path.equals(baseWithoutTrailingSlash) || path.startsWith(baseWithoutTrailingSlash + "/");
    }

    private static int port(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static URI url(JsonNode node, String field, List<String> errors) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isTextual() || value.asText().isBlank()) {
            errors.add("'" + field + "' fehlt oder ist leer");
            return null;
        }
        return validateUri(field, value.asText().strip(), errors);
    }

    private static URI validateUri(String label, String text, List<String> errors) {
        try {
            URI uri = new URI(text);
            boolean schemeOk = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
            if (!schemeOk || uri.getHost() == null) {
                errors.add("'" + label + "' ist keine gültige http(s)-URL: " + text);
                return null;
            }
            if (uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || suspiciousPath(uri.getRawPath())) {
                errors.add("'" + label + "' darf keine Zugangsdaten, Query, Fragment, relative oder kodierte Pfadsegmente enthalten");
                return null;
            }
            return uri;
        } catch (java.net.URISyntaxException e) {
            errors.add("'" + label + "' ist keine gültige http(s)-URL: " + text);
            return null;
        }
    }

    private static boolean suspiciousPath(String rawPath) {
        if (rawPath == null) {
            return false;
        }
        String lower = rawPath.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("%") || lower.contains(";") || lower.contains("\\")
                || java.util.Arrays.asList(lower.split("/")).contains("..")
                || java.util.Arrays.asList(lower.split("/")).contains(".");
    }

    private static List<URI> allowlist(JsonNode root, List<String> errors) {
        JsonNode node = root.get("allowlist");
        if (node == null || !node.isArray() || node.isEmpty()) {
            errors.add("'allowlist' fehlt oder ist leer");
            return List.of();
        }
        List<URI> result = new ArrayList<>();
        for (int i = 0; i < node.size(); i++) {
            JsonNode entry = node.get(i);
            if (!entry.isTextual()) {
                errors.add("'allowlist[" + i + "]' muss eine URL sein");
                continue;
            }
            URI uri = validateUri("allowlist[" + i + "]", entry.asText().strip(), errors);
            if (uri != null) {
                result.add(uri);
            }
        }
        return result;
    }

    private static Config.BasicAuth basicAuth(JsonNode root, SecretSource secrets, List<String> errors) {
        JsonNode node = root.get("basicAuth");
        if (node == null || !node.isObject()) {
            errors.add("'basicAuth' fehlt (userRef und passwordRef erwartet)");
            return null;
        }
        rejectUnknownKeys(node, Set.of("userRef", "passwordRef"), "basicAuth", errors);
        String user = secret(node, "userRef", "basicAuth", secrets, errors);
        String password = secret(node, "passwordRef", "basicAuth", secrets, errors);
        return user == null || password == null ? null : new Config.BasicAuth(user, password);
    }

    private static List<Config.Persona> personas(JsonNode root, SecretSource secrets, List<String> errors) {
        JsonNode node = root.get("personas");
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            errors.add("'personas' muss eine Liste sein");
            return List.of();
        }
        List<Config.Persona> result = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < node.size(); i++) {
            JsonNode p = node.get(i);
            String location = "personas[" + i + "]";
            if (!p.isObject()) {
                errors.add("'" + location + "' muss ein Objekt sein");
                continue;
            }
            rejectUnknownKeys(p, Set.of("name", "role", "username", "passwordRef"), location, errors);
            String name = text(p, "name", location, errors);
            String role = text(p, "role", location, errors);
            String username = text(p, "username", location, errors);
            String password = secret(p, "passwordRef", location, secrets, errors);
            if (name != null && !names.add(name)) {
                errors.add("Persona '" + name + "' ist doppelt definiert");
            }
            if (name != null && role != null && username != null && password != null) {
                result.add(new Config.Persona(name, role, username, password));
            }
        }
        return result;
    }

    private static String text(JsonNode node, String field, String location, List<String> errors) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            errors.add("'" + location + "." + field + "' fehlt oder ist leer");
            return null;
        }
        return value.asText().strip();
    }

    private static String secret(JsonNode node, String field, String location, SecretSource secrets, List<String> errors) {
        String reference = text(node, field, location, errors);
        if (reference == null) {
            return null;
        }
        try {
            return secrets.resolve(reference).orElseGet(() -> {
                errors.add("'" + location + "." + field + "': Secret '" + reference + "' ist nicht gesetzt");
                return null;
            });
        } catch (IllegalArgumentException e) {
            errors.add("'" + location + "." + field + "': " + e.getMessage());
            return null;
        }
    }

    private static void rejectUnknownKeys(JsonNode node, Set<String> allowed, String location, List<String> errors) {
        node.fieldNames().forEachRemaining(name -> {
            if (!allowed.contains(name)) {
                errors.add("Unbekannter Schlüssel '" + location + "." + name + "'");
            }
        });
    }

    private static int integer(JsonNode root, String field, int defaultValue, List<String> errors) {
        JsonNode value = root.get(field);
        if (value == null || value.isNull()) {
            return defaultValue;
        }
        if (!value.isInt() || value.asInt() < 1) {
            errors.add("'" + field + "' muss eine ganze Zahl >= 1 sein");
            return defaultValue;
        }
        return value.asInt();
    }

    private static List<String> masterData(JsonNode root, List<String> errors) {
        JsonNode node = root.get("masterData");
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            errors.add("'masterData' muss eine Liste von Namen sein");
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (int i = 0; i < node.size(); i++) {
            JsonNode entry = node.get(i);
            if (!entry.isTextual() || entry.asText().isBlank()) {
                errors.add("'masterData[" + i + "]' muss ein Name sein");
            } else {
                result.add(entry.asText().strip());
            }
        }
        return List.copyOf(result);
    }

    private static String supportEmail(JsonNode root, List<String> errors) {
        JsonNode value = root.get("supportEmail");
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual() || !value.asText().strip().matches("[^@\\s,;<>?&=]+@[^@\\s,;<>?&=]+")) {
            errors.add("'supportEmail' muss eine einzelne E-Mail-Adresse sein");
            return null;
        }
        return value.asText().strip();
    }

    private static boolean booleanValue(JsonNode root, String field, boolean defaultValue, List<String> errors) {
        JsonNode value = root.get(field);
        if (value == null || value.isNull()) {
            return defaultValue;
        }
        if (!value.isBoolean()) {
            errors.add("'" + field + "' muss true oder false sein");
            return defaultValue;
        }
        return value.asBoolean();
    }
}
