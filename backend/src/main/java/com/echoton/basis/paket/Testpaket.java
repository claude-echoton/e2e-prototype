package com.echoton.basis.paket;

import java.util.List;

/** {@code runtime} ist die im Manifest deklarierte, mit der laufenden Runtime vereinbare Versionsspanne. */
public record Testpaket(String name, String version, String runtime, List<Szenario> szenarien) {
}
