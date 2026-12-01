import { DatePipe } from '@angular/common';
import { Component, input, output } from '@angular/core';
import { Run, STATUS_TEXT } from './run';
import { TreeNode, REVERSIBILITY_TEXT, Scenario } from './scenario';

@Component({
  imports: [DatePipe],
  selector: 'app-tree-nodes',
  templateUrl: './tree-nodes.html',
})
export class TreeNodes {
  protected readonly statusText = STATUS_TEXT;
  protected readonly reversibilityText = REVERSIBILITY_TEXT;

  readonly nodes = input.required<TreeNode[]>();
  readonly selected = input<Scenario | undefined>();
  readonly runs = input<Record<string, Run>>({});
  readonly selectScenario = output<Scenario>();
  readonly start = output<Scenario>();
  readonly dataStart = output<Scenario>();
}
