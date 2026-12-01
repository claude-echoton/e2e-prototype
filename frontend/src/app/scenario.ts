export type Reversibility = 'full' | 'partial' | 'none';

export const REVERSIBILITY_TEXT: Record<Reversibility, string> = {
  full: 'vollständig rückbaubar',
  partial: 'teilweise rückbaubar',
  none: 'nicht rückbaubar',
};

export interface Scenario {
  id: string;
  title: string;
  path: string[];
  tags: string[];
  text: string;
  dataMode: boolean;
  reversibility: Reversibility;
  available: boolean;
  unavailableReason: string | null;
  status: 'released' | 'draft';
  /** The scenario text differs from the hash in the manifest: the code was written for an older version of the text. */
  outdated: boolean;
}

export interface PackageInfo {
  name: string;
  version: string;
  runtime: string;
  runtimeVersion: string;
  warnings: string[];
}

export function smokeScenarios(scenarios: Scenario[]): Scenario[] {
  return scenarios.filter((s) => s.tags.includes('smoke'));
}

export interface TreeNode {
  name: string;
  children: TreeNode[];
  scenario?: Scenario;
}

/** Builds a tree from the hierarchy paths (area, feature, scenario). The order of the package is preserved. */
export function buildTree(scenarios: Scenario[]): TreeNode[] {
  const roots: TreeNode[] = [];
  for (const scenario of scenarios) {
    let level = roots;
    scenario.path.forEach((name, index) => {
      const leaf = index === scenario.path.length - 1;
      let node = leaf ? undefined : level.find((n) => n.name === name && !n.scenario);
      if (!node) {
        node = { name, children: [], scenario: leaf ? scenario : undefined };
        level.push(node);
      }
      level = node.children;
    });
  }
  return roots;
}
