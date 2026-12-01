package com.echoton.basis.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/** Resolves secret references of the YAML: {@code env:NAME} or {@code secret:NAME} (Docker secret as a file). */
public class SecretSource {

    private final Map<String, String> environment;
    private final Path secretsDirectory;

    public SecretSource(Map<String, String> environment, Path secretsDirectory) {
        this.environment = environment;
        this.secretsDirectory = secretsDirectory;
    }

    /**
     * @return the value, empty if absent
     * @throws IllegalArgumentException for an unknown reference format
     */
    public Optional<String> resolve(String reference) {
        if (reference.startsWith("env:")) {
            String name = reference.substring(4);
            return nonEmpty(environment.get(name));
        }
        if (reference.startsWith("secret:")) {
            String name = reference.substring(7);
            if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains("..")) {
                throw new IllegalArgumentException("ungültiger Secret-Name '" + name + "'");
            }
            Path file = secretsDirectory.resolve(name);
            if (!Files.isRegularFile(file)) {
                return Optional.empty();
            }
            try {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                return nonEmpty(content.strip());
            } catch (IOException e) {
                return Optional.empty();
            }
        }
        throw new IllegalArgumentException("Referenz muss mit 'env:' oder 'secret:' beginnen");
    }

    private static Optional<String> nonEmpty(String value) {
        return value == null || value.isEmpty() ? Optional.empty() : Optional.of(value);
    }
}
