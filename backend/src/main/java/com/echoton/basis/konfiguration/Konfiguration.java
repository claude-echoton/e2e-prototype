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
        int retentionTage,
        int szenarioZeitlimitMinuten,
        boolean draftSichtbar,
        boolean artefakteAufzeichnen,
        String supportEmail,
        List<String> stammdaten,
        boolean datenbankZugang) {

    public record BasicAuth(String benutzer, String passwort) {
        @Override
        public String toString() {
            return "BasicAuth[benutzer=" + benutzer + ", passwort=***]";
        }
    }

    public record Persona(String name, String rolle, String benutzername, String passwort) {
        @Override
        public String toString() {
            return "Persona[name=" + name + ", rolle=" + rolle + ", benutzername=" + benutzername + ", passwort=***]";
        }
    }
}
