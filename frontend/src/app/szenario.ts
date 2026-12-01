export type Reversibilitaet = 'full' | 'partial' | 'none';

export const REVERSIBILITAET_TEXT: Record<Reversibilitaet, string> = {
  full: 'vollständig rückbaubar',
  partial: 'teilweise rückbaubar',
  none: 'nicht rückbaubar',
};

export interface Szenario {
  id: string;
  title: string;
  path: string[];
  tags: string[];
  text: string;
  dataMode: boolean;
  reversibility: Reversibilitaet;
  available: boolean;
  unavailableReason: string | null;
  status: 'released' | 'draft';
  /** Der Szenariotext weicht vom Hash im Manifest ab: Der Code stammt aus einer älteren Textversion. */
  outdated: boolean;
}

export interface PaketInfo {
  name: string;
  version: string;
  runtime: string;
  runtimeVersion: string;
  warnings: string[];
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
    szenario.path.forEach((name, index) => {
      const blatt = index === szenario.path.length - 1;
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
