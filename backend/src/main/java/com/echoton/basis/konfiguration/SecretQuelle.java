package com.echoton.basis.konfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/** Löst Secret-Referenzen der YAML auf: {@code env:NAME} oder {@code secret:NAME} (Docker-Secret als Datei). */
public class SecretQuelle {

    private final Map<String, String> umgebung;
    private final Path secretsVerzeichnis;

    public SecretQuelle(Map<String, String> umgebung, Path secretsVerzeichnis) {
        this.umgebung = umgebung;
        this.secretsVerzeichnis = secretsVerzeichnis;
    }

    /**
     * @return der Wert, leer wenn nicht vorhanden
     * @throws IllegalArgumentException bei unbekanntem Format der Referenz
     */
    public Optional<String> aufloesen(String referenz) {
        if (referenz.startsWith("env:")) {
            String name = referenz.substring(4);
            return nichtLeer(umgebung.get(name));
        }
        if (referenz.startsWith("secret:")) {
            String name = referenz.substring(7);
            if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains("..")) {
                throw new IllegalArgumentException("ungültiger Secret-Name '" + name + "'");
            }
            Path datei = secretsVerzeichnis.resolve(name);
            if (!Files.isRegularFile(datei)) {
                return Optional.empty();
            }
            try {
                String inhalt = Files.readString(datei, StandardCharsets.UTF_8);
                return nichtLeer(inhalt.strip());
            } catch (IOException e) {
                return Optional.empty();
            }
        }
        throw new IllegalArgumentException("Referenz muss mit 'env:' oder 'secret:' beginnen");
    }

    private static Optional<String> nichtLeer(String wert) {
        return wert == null || wert.isEmpty() ? Optional.empty() : Optional.of(wert);
    }
}
