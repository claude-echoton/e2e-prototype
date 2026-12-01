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
 * Replaces known secrets with {@value #PLACEHOLDER}, also JSON-escaped, URL-encoded and as Base64.
 */
public final class Masking {

    public static final String PLACEHOLDER = "***";

    private final List<String> patterns;

    public Masking(List<String> secrets) {
        Set<String> all = new LinkedHashSet<>();
        for (String secret : secrets) {
            if (secret == null || secret.isEmpty()) {
                continue;
            }
            all.add(secret);
            all.add(jsonEscaped(secret));
            String url = URLEncoder.encode(secret, StandardCharsets.UTF_8);
            String component = url.replace("+", "%20").replace("*", "%2A").replace("%7E", "~").replace("%21", "!")
                    .replace("%27", "'").replace("%28", "(").replace("%29", ")");
            for (String v : List.of(url, url.replace("+", "%20"), component)) {
                all.add(v);
                all.add(lowercaseHex(v));
            }
            all.add(Base64.getEncoder().encodeToString(secret.getBytes(StandardCharsets.UTF_8)));
            all.add(Base64.getEncoder().withoutPadding().encodeToString(secret.getBytes(StandardCharsets.UTF_8)));
        }
        List<String> sortedPatterns = new ArrayList<>(all);
        sortedPatterns.removeIf(String::isEmpty);
        // Longer ones first so a short secret does not split a longer one.
        sortedPatterns.sort(Comparator.comparingInt(String::length).reversed());
        this.patterns = List.copyOf(sortedPatterns);
    }

    public String mask(String text) {
        if (text == null) {
            return null;
        }
        String result = text;
        for (String m : patterns) {
            result = result.replace(m, PLACEHOLDER);
        }
        return result;
    }

    /** Masks text content. Bytes that are not valid UTF-8 (images, fonts) stay unchanged. */
    public byte[] mask(byte[] content) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content)).toString();
            String masked = mask(text);
            return masked.equals(text) ? content : masked.getBytes(StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            return content;
        }
    }

    private static String lowercaseHex(String text) {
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
