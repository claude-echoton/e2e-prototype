package com.echoton.basis.paket;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Hash eines Szenariotexts: Grundlage der Szenario-Version und der Erkennung veralteten Codes. */
public final class Textversion {

    /** Länge des Kurzhashs in Hex-Zeichen. */
    public static final int KURZ = 12;

    private Textversion() {
    }

    /** SHA-256 als Hex-String (64 Zeichen, Kleinbuchstaben). */
    public static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Die ersten {@value #KURZ} Zeichen des Hashs. */
    public static String kurzhash(String text) {
        return hash(text).substring(0, KURZ);
    }
}
