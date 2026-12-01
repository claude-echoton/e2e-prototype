import { baueBaum, smokeSzenarien, Szenario } from './szenario';

const szenario = (id: string, pfad: string[]): Szenario => ({
  id,
  titel: pfad[pfad.length - 1],
  pfad,
  tags: [],
  text: `Text ${id}`,
  datenModus: true,
  reversibilitaet: 'vollstaendig',
  verfuegbar: true,
  nichtVerfuegbarGrund: null,
  status: 'released',
  veraltet: false,
});

describe('baueBaum', () => {
  it('gruppiert Szenarien nach Bereich und Feature', () => {
    const baum = baueBaum([
      szenario('a', ['Anträge', 'Erfassung', 'Anlegen']),
      szenario('b', ['Anträge', 'Erfassung', 'Ändern']),
      szenario('c', ['Anträge', 'Bearbeitung', 'Genehmigen']),
    ]);

    expect(baum.map((k) => k.name)).toEqual(['Anträge']);
    const features = baum[0].kinder;
    expect(features.map((k) => k.name)).toEqual(['Erfassung', 'Bearbeitung']);
    expect(features[0].kinder.map((k) => k.szenario?.id)).toEqual(['a', 'b']);
    expect(features[1].kinder.map((k) => k.szenario?.id)).toEqual(['c']);
  });

  it('liefert für eine leere Liste einen leeren Baum', () => {
    expect(baueBaum([])).toEqual([]);
  });
});

describe('smokeSzenarien', () => {
  it('liefert nur Szenarien mit dem Tag smoke', () => {
    const smoke = { ...szenario('a', ['A']), tags: ['smoke', 'lesen'] };
    const normal = { ...szenario('b', ['B']), tags: ['regression'] };

    expect(smokeSzenarien([smoke, normal]).map((s) => s.id)).toEqual(['a']);
  });
});
