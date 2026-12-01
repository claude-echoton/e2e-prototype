import { DatePipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { Run, STATUS_TEXT } from './run';

@Component({
  imports: [DatePipe],
  selector: 'app-history',
  templateUrl: './history.html',
})
export class RunHistory {
  protected readonly statusText = STATUS_TEXT;

  readonly runs = input.required<Run[]>();
  readonly titles = input<Map<string, string>>(new Map());

  protected titleOf(run: Run): string {
    return this.titles().get(run.scenarioId) ?? run.scenarioId;
  }
}
