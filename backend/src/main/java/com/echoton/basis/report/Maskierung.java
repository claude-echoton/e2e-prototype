package com.echoton.basis.report;

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ersetzt bekannte Secrets durch {@value #PLATZHALTER}, auch JSON-escaped, URL-kodiert und als Base64.
 */
public final class Maskierung {

    public static final String PLATZHALTER = "***";

    private final List<String> muster;

    public Maskierung(List<String> secrets) {
        Set<String> alle = new LinkedHashSet<>();
        for (String secret : secrets) {
            if (secret == null || secret.isEmpty()) {
                continue;
            }
            alle.add(secret);
            alle.add(jsonEscaped(secret));
            String url = URLEncoder.encode(secret, StandardCharsets.UTF_8);
            String komponente = url.replace("+", "%20").replace("*", "%2A").replace("%7E", "~").replace("%21", "!")
                    .replace("%27", "'").replace("%28", "(").replace("%29", ")");
            for (String v : List.of(url, url.replace("+", "%20"), komponente)) {
                alle.add(v);
                alle.add(kleinschreibungHex(v));
            }
            alle.add(Base64.getEncoder().encodeToString(secret.getBytes(StandardCharsets.UTF_8)));
            alle.add(Base64.getEncoder().withoutPadding().encodeToString(secret.getBytes(StandardCharsets.UTF_8)));
        }
        List<String> sortiert = new ArrayList<>(alle);
        sortiert.removeIf(String::isEmpty);
        // Längere zuerst, damit ein kurzes Secret ein längeres nicht zerteilt.
        sortiert.sort(Comparator.comparingInt(String::length).reversed());
        this.muster = List.copyOf(sortiert);
    }

    public String maskiere(String text) {
        if (text == null) {
            return null;
        }
        String ergebnis = text;
        for (String m : muster) {
            ergebnis = ergebnis.replace(m, PLATZHALTER);
        }
        return ergebnis;
    }

    /** Maskiert Textinhalte. Bytes, die kein gültiges UTF-8 sind (Bilder, Schriften), bleiben unverändert. */
    public byte[] maskiere(byte[] inhalt) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(inhalt)).toString();
            String maskiert = maskiere(text);
            return maskiert.equals(text) ? inhalt : maskiert.getBytes(StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            return inhalt;
        }
    }

    private static String kleinschreibungHex(String text) {
        return java.util.regex.Pattern.compile("%[0-9A-F]{2}").matcher(text)
                .replaceAll(m -> m.group().toLowerCase(java.util.Locale.ROOT));
    }

    private static String jsonEscaped(String text) {
        StringBuilder sb = new StringBuilder();
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
