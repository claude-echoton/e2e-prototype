import { buildTree, smokeScenarios, Scenario } from './scenario';

const scenario = (id: string, path: string[]): Scenario => ({
  id,
  title: path[path.length - 1],
  path,
  tags: [],
  text: `Text ${id}`,
  dataMode: true,
  reversibility: 'full',
  available: true,
  unavailableReason: null,
  status: 'released',
  outdated: false,
});

describe('buildTree', () => {
  it('groups scenarios by area and feature', () => {
    const tree = buildTree([
      scenario('a', ['Anträge', 'Erfassung', 'Anlegen']),
      scenario('b', ['Anträge', 'Erfassung', 'Ändern']),
      scenario('c', ['Anträge', 'Bearbeitung', 'Genehmigen']),
    ]);

    expect(tree.map((k) => k.name)).toEqual(['Anträge']);
    const features = tree[0].children;
    expect(features.map((k) => k.name)).toEqual(['Erfassung', 'Bearbeitung']);
    expect(features[0].children.map((k) => k.scenario?.id)).toEqual(['a', 'b']);
    expect(features[1].children.map((k) => k.scenario?.id)).toEqual(['c']);
  });

  it('returns an empty tree for an empty list', () => {
    expect(buildTree([])).toEqual([]);
  });
});

describe('smokeScenarios', () => {
  it('returns only scenarios with the tag smoke', () => {
    const smoke = { ...scenario('a', ['A']), tags: ['smoke', 'lesen'] };
    const regular = { ...scenario('b', ['B']), tags: ['regression'] };

    expect(smokeScenarios([smoke, regular]).map((s) => s.id)).toEqual(['a']);
  });
});
