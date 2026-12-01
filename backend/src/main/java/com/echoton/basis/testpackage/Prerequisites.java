package com.echoton.basis.testpackage;

import java.util.List;

/**
 * What the environment must offer for a scenario: personas and master data (names the instance's configuration
 * confirms) and whether access to the customer DB is needed.
 */
public record Prerequisites(List<String> personas, List<String> masterData, boolean database) {

    public static final Prerequisites NONE = new Prerequisites(List.of(), List.of(), false);
}
