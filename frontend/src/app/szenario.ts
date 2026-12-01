export type Reversibilitaet = 'vollstaendig' | 'teilweise' | 'nicht-moeglich';

export const REVERSIBILITAET_TEXT: Record<Reversibilitaet, string> = {
  vollstaendig: 'vollständig rückbaubar',
  teilweise: 'teilweise rückbaubar',
  'nicht-moeglich': 'nicht rückbaubar',
};

export interface Szenario {
  id: string;
  titel: string;
  pfad: string[];
  tags: string[];
  text: string;
  datenModus: boolean;
  reversibilitaet: Reversibilitaet;
  verfuegbar: boolean;
  nichtVerfuegbarGrund: string | null;
  status: 'released' | 'draft';
  /** Der Szenariotext weicht vom Hash im Manifest ab: Der Code stammt aus einer älteren Textversion. */
  veraltet: boolean;
}

export interface PaketInfo {
  name: string;
  version: string;
  runtime: string;
  runtimeVersion: string;
  warnungen: string[];
}

export function smokeSzenarien(szenarien: Szenario[]): Szenario[] {
  return szenarien.filter((s) => s.tags.includes('smoke'));
}

export interface BaumKnoten {
  name: string;
  kinder: BaumKnoten[];
  szenario?: Szenario;
}

/** Baut aus den Hierarchiepfaden (Bereich, Feature, Szenario) einen Baum. Die Reihenfolge des Pakets bleibt erhalten. */
export function baueBaum(szenarien: Szenario[]): BaumKnoten[] {
  const wurzeln: BaumKnoten[] = [];
  for (const szenario of szenarien) {
    let ebene = wurzeln;
    szenario.pfad.forEach((name, index) => {
      const blatt = index === szenario.pfad.length - 1;
      let knoten = blatt ? undefined : ebene.find((k) => k.name === name && !k.szenario);
      if (!knoten) {
        knoten = { name, kinder: [], szenario: blatt ? szenario : undefined };
        ebene.push(knoten);
      }
      ebene = knoten.kinder;
    });
  }
  return wurzeln;
}
