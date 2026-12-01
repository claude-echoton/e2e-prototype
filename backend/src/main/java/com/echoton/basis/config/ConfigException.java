package com.echoton.basis.config;

import java.util.List;

/** The configuration is missing or invalid. The message lists all violations. */
public class ConfigException extends RuntimeException {

    private final List<String> errors;

    public ConfigException(List<String> errors) {
        super("Ungültige Konfiguration:\n- " + String.join("\n- ", errors));
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }
}
