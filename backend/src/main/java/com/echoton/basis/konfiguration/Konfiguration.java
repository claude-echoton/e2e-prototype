package com.echoton.basis.konfiguration;

import java.net.URI;
import java.util.List;

/** Validierte Konfiguration einer Instanz. Secrets sind bereits aufgelöst und tauchen in {@code toString} nie auf. */
public record Konfiguration(
        URI appUrl,
        URI idpUrl,
        List<URI> allowlist,
        BasicAuth basicAuth,
        List<Persona> personas,
        int retentionDays,
        int scenarioTimeLimitMinutes,
        boolean draftVisible,
        boolean recordArtifacts,
        String supportEmail,
        List<String> masterData,
        boolean databaseAccess) {

    public record BasicAuth(String user, String password) {
        @Override
        public String toString() {
            return "BasicAuth[user=" + user + ", password=***]";
        }
    }

    public record Persona(String name, String role, String username, String password) {
        @Override
        public String toString() {
            return "Persona[name=" + name + ", role=" + role + ", username=" + username + ", password=***]";
        }
    }
}
