package com.echoton.basis.testpackage;

import java.util.List;

/** {@code runtime} is the version range declared in the manifest that is compatible with the running runtime. */
public record TestPackage(String name, String version, String runtime, List<Scenario> scenarios) {
}
