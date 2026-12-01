package com.echoton.basis.paket;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SemVer-Spanne der kompatiblen Runtime, z. B. {@code >=0.1.0 <1.0.0}, {@code ^0.1.0}, {@code ~1.2.3} oder
 * {@code 1.2.3}. Vergleiche in einer Alternative gelten gemeinsam, Alternativen trennt {@code ||}. Vorabversionen und
 * Teilversionen (ohne Patch) werden nicht unterstützt.
 */
public final class Versionsspanne {

    private static final Pattern VERGLEICH = Pattern
            .compile("\\s*(>=|<=|>|<|=|\\^|~)?\\s*(\\d+)\\.(\\d+)\\.(\\d+)\\s*,?");

    /** Eine Version im Format major.minor.patch. */
    public record Version(int major, int minor, int patch) implements Comparable<Version> {

        public static Version parse(String text) {
            Matcher m = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)").matcher(text == null ? "" : text.strip());
            if (!m.matches()) {
                throw new IllegalArgumentException("keine Version im Format major.minor.patch: '" + text + "'");
            }
            return new Version(zahl(m.group(1)), zahl(m.group(2)), zahl(m.group(3)));
        }

        @Override
        public int compareTo(Version o) {
            int c = Integer.compare(major, o.major);
            if (c == 0) {
                c = Integer.compare(minor, o.minor);
            }
            return c != 0 ? c : Integer.compare(patch, o.patch);
        }

        @Override
        public String toString() {
            return major + "." + minor + "." + patch;
        }
    }

    private record Grenze(String operator, Version version) {
        boolean erfuellt(Version v) {
            int c = v.compareTo(version);
            return switch (operator) {
                case ">=" -> c >= 0;
                case ">" -> c > 0;
                case "<=" -> c <= 0;
                case "<" -> c < 0;
                default -> c == 0;
            };
        }
    }

    private final String text;
    private final List<List<Grenze>> alternativen;

    private Versionsspanne(String text, List<List<Grenze>> alternativen) {
        this.text = text;
        this.alternativen = alternativen;
    }

    /** @throws IllegalArgumentException wenn die Spanne nicht lesbar ist */
    public static Versionsspanne parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("leer");
        }
        List<List<Grenze>> alternativen = new ArrayList<>();
        for (String teil : text.split("\\|\\|", -1)) {
            alternativen.add(alternative(teil));
        }
        return new Versionsspanne(text.strip(), List.copyOf(alternativen));
    }

    private static List<Grenze> alternative(String teil) {
        if (teil.isBlank()) {
            throw new IllegalArgumentException("leere Alternative");
        }
        List<Grenze> grenzen = new ArrayList<>();
        Matcher m = VERGLEICH.matcher(teil);
        int pos = 0;
        while (pos < teil.length()) {
            m.region(pos, teil.length());
            if (!m.lookingAt()) {
                throw new IllegalArgumentException("nicht lesbar ab '" + teil.substring(pos).strip() + "'");
            }
            Version v = new Version(zahl(m.group(2)), zahl(m.group(3)), zahl(m.group(4)));
            String op = m.group(1) == null ? "=" : m.group(1);
            switch (op) {
                case "^" -> {
                    grenzen.add(new Grenze(">=", v));
                    grenzen.add(new Grenze("<", v.major() > 0 ? new Version(v.major() + 1, 0, 0)
                            : v.minor() > 0 ? new Version(0, v.minor() + 1, 0) : new Version(0, 0, v.patch() + 1)));
                }
                case "~" -> {
                    grenzen.add(new Grenze(">=", v));
                    grenzen.add(new Grenze("<", new Version(v.major(), v.minor() + 1, 0)));
                }
                default -> grenzen.add(new Grenze(op, v));
            }
            pos = m.end();
        }
        return grenzen;
    }

    public boolean erlaubt(Version version) {
        return alternativen.stream().anyMatch(a -> a.stream().allMatch(g -> g.erfuellt(version)));
    }

    @Override
    public String toString() {
        return text;
    }

    private static int zahl(String ziffern) {
        try {
            return Integer.parseInt(ziffern);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Zahl zu groß: " + ziffern);
        }
    }
}
