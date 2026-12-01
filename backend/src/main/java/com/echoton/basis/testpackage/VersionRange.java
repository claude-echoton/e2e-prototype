package com.echoton.basis.testpackage;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SemVer range of the compatible runtime, e.g. {@code >=0.1.0 <1.0.0}, {@code ^0.1.0}, {@code ~1.2.3} or
 * {@code 1.2.3}. Comparisons within one alternative apply together, alternatives are separated by {@code ||}.
 * Prereleases and partial versions (without patch) are not supported.
 */
public final class VersionRange {

    private static final Pattern COMPARISON = Pattern
            .compile("\\s*(>=|<=|>|<|=|\\^|~)?\\s*(\\d+)\\.(\\d+)\\.(\\d+)\\s*,?");

    public record Version(int major, int minor, int patch) implements Comparable<Version> {

        public static Version parse(String text) {
            Matcher m = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)").matcher(text == null ? "" : text.strip());
            if (!m.matches()) {
                throw new IllegalArgumentException("keine Version im Format major.minor.patch: '" + text + "'");
            }
            return new Version(number(m.group(1)), number(m.group(2)), number(m.group(3)));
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

    private record Bound(String operator, Version version) {
        boolean satisfied(Version v) {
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
    private final List<List<Bound>> alternatives;

    private VersionRange(String text, List<List<Bound>> alternatives) {
        this.text = text;
        this.alternatives = alternatives;
    }

    public static VersionRange parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("leer");
        }
        List<List<Bound>> alternatives = new ArrayList<>();
        for (String part : text.split("\\|\\|", -1)) {
            alternatives.add(alternative(part));
        }
        return new VersionRange(text.strip(), List.copyOf(alternatives));
    }

    private static List<Bound> alternative(String part) {
        if (part.isBlank()) {
            throw new IllegalArgumentException("leere Alternative");
        }
        List<Bound> bounds = new ArrayList<>();
        Matcher m = COMPARISON.matcher(part);
        int pos = 0;
        while (pos < part.length()) {
            m.region(pos, part.length());
            if (!m.lookingAt()) {
                throw new IllegalArgumentException("nicht lesbar ab '" + part.substring(pos).strip() + "'");
            }
            Version v = new Version(number(m.group(2)), number(m.group(3)), number(m.group(4)));
            String op = m.group(1) == null ? "=" : m.group(1);
            switch (op) {
                case "^" -> {
                    bounds.add(new Bound(">=", v));
                    bounds.add(new Bound("<", v.major() > 0 ? new Version(v.major() + 1, 0, 0)
                            : v.minor() > 0 ? new Version(0, v.minor() + 1, 0) : new Version(0, 0, v.patch() + 1)));
                }
                case "~" -> {
                    bounds.add(new Bound(">=", v));
                    bounds.add(new Bound("<", new Version(v.major(), v.minor() + 1, 0)));
                }
                default -> bounds.add(new Bound(op, v));
            }
            pos = m.end();
        }
        return bounds;
    }

    public boolean allowed(Version version) {
        return alternatives.stream().anyMatch(a -> a.stream().allMatch(g -> g.satisfied(version)));
    }

    @Override
    public String toString() {
        return text;
    }

    private static int number(String digits) {
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Zahl zu groß: " + digits);
        }
    }
}
