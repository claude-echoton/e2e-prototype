import { DatePipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { MatTableModule } from '@angular/material/table';
import { Run, STATUS_TEXT } from './run';

@Component({
  imports: [DatePipe, MatTableModule],
  selector: 'app-history',
  templateUrl: './history.html',
})
export class RunHistory {
  protected readonly columns = ['createdAt', 'scenario', 'status', 'name', 'scenarioVersion', 'packageVersion'];

  readonly runs = input.required<Run[]>();
  readonly titles = input<Map<string, string>>(new Map());

  protected statusOf(run: Run): string {
    return STATUS_TEXT[run.status];
  }

  protected titleOf(run: Run): string {
    return this.titles().get(run.scenarioId) ?? run.scenarioId;
  }
}
