package com.echoton.basis.testpackage;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Hash of a scenario text: basis of the scenario version and of detecting outdated code. */
public final class TextVersion {

    public static final int SHORT = 12;

    private TextVersion() {
    }

    /** SHA-256 as hex string (64 characters, lowercase). */
    public static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The first {@value #SHORT} characters of the hash. */
    public static String shortHash(String text) {
        return hash(text).substring(0, SHORT);
    }
}
