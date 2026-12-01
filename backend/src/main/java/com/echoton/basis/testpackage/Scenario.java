package com.echoton.basis.testpackage;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;

/**
 * A scenario of the test package with hierarchy path (area, feature, scenario), tags and scenario text.
 * {@code spec} is the path of the Playwright file relative to the package, {@code null} if the manifest names no code.
 * {@code reversibility} defaults to {@code NONE} without a manifest entry, {@code prerequisites} to empty.
 * {@code timeLimitMinutes} overrides the instance's time limit, {@code null} means: instance default.
 * {@code status} is the release status. {@code textHash} is the hash of the text version the code was created from
 * (manifest, {@code null} if not tracked); if it differs from the hash of the scenario text, the code is
 * {@code outdated}.
 */
public record Scenario(String id, String title, List<String> path, List<String> tags, String text,
        @JsonIgnore String spec, @JsonIgnore Integer timeLimitMinutes, boolean dataMode, Reversibility reversibility,
        Prerequisites prerequisites, ReleaseStatus status, @JsonIgnore String textHash, boolean outdated) {
}
