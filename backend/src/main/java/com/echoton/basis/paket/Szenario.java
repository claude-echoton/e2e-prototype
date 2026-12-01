package com.echoton.basis.paket;

import java.util.List;

/** Ein Szenario des Testpakets mit Hierarchiepfad (Bereich, Feature, Szenario), Tags und Szenariotext. */
public record Szenario(String id, String titel, List<String> pfad, List<String> tags, String text) {
}
