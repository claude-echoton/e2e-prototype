import { afterNextRender, Component, effect, input, output, viewChild } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTree, MatTreeModule } from '@angular/material/tree';
import { Run, STATUS_TEXT } from './run';
import { TreeNode, Scenario } from './scenario';

@Component({
  imports: [MatTreeModule, MatIconModule],
  selector: 'app-tree-nodes',
  styleUrl: './tree-nodes.css',
  templateUrl: './tree-nodes.html',
})
export class TreeNodes {
  protected readonly statusText = STATUS_TEXT;
  private readonly tree = viewChild.required(MatTree);

  readonly nodes = input.required<TreeNode[]>();
  readonly selected = input<Scenario | undefined>();
  readonly runs = input<Record<string, Run>>({});
  readonly selectScenario = output<Scenario>();

  protected readonly children = (node: TreeNode): TreeNode[] => node.children;
  protected readonly isGroup = (_: number, node: TreeNode): boolean => !node.scenario;

  constructor() {
    afterNextRender(() => this.tree().expandAll());
    effect(() => {
      this.nodes();
      queueMicrotask(() => this.tree().expandAll());
    });
  }
}
