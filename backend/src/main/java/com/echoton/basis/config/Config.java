package com.echoton.basis.config;

import java.net.URI;
import java.util.List;

/** Validated configuration of an instance. Secrets are already resolved and never show up in {@code toString}. */
public record Config(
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
