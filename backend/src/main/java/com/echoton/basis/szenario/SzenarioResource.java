package com.echoton.basis.szenario;

import com.echoton.basis.paket.Freigabe;
import com.echoton.basis.paket.PaketHolder;
import com.echoton.basis.paket.Reversibilitaet;
import com.echoton.basis.paket.Szenario;
import com.echoton.basis.paket.Voraussetzungen;
import com.echoton.basis.paket.Voraussetzungspruefung;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

@Path("/api/szenarien")
public class SzenarioResource {

    @Inject
    PaketHolder paketHolder;
    @Inject
    Voraussetzungspruefung pruefung;

    /** Ein Szenario samt Verfügbarkeit in dieser Instanz; {@code nichtVerfuegbarGrund} ist {@code null}, wenn verfügbar. */
    public record SzenarioAnsicht(String id, String titel, List<String> pfad, List<String> tags, String text,
            boolean datenModus, Reversibilitaet reversibilitaet, Voraussetzungen voraussetzungen,
            boolean verfuegbar, String nichtVerfuegbarGrund, Freigabe status, boolean veraltet) {
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public List<SzenarioAnsicht> szenarien() {
        return paketHolder.sichtbareSzenarien().stream().map(this::ansicht).toList();
    }

    private SzenarioAnsicht ansicht(Szenario s) {
        String grund = pruefung.nichtVerfuegbar(s).orElse(null);
        return new SzenarioAnsicht(s.id(), s.titel(), s.pfad(), s.tags(), s.text(), s.datenModus(),
                s.reversibilitaet(), s.voraussetzungen(), grund == null, grund, s.status(), s.veraltet());
    }
}
