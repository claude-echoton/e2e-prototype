package com.echoton.basis.auth;

import io.smallrye.config.ConfigMapping;

/** Zugang des gemeinsamen Basic-Auth-Benutzers. Fehlt ein Wert, bricht der Start ab. */
@ConfigMapping(prefix = "basis.auth")
public interface AuthKonfiguration {

    String user();

    String password();
}
