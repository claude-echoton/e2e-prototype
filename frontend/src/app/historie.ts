import { DatePipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { Lauf, STATUS_TEXT } from './lauf';

@Component({
  imports: [DatePipe],
  selector: 'app-historie',
  templateUrl: './historie.html',
})
export class Historie {
  protected readonly statusText = STATUS_TEXT;

  readonly laeufe = input.required<Lauf[]>();
  readonly titel = input<Map<string, string>>(new Map());

  protected titelVon(lauf: Lauf): string {
    return this.titel().get(lauf.scenarioId) ?? lauf.scenarioId;
  }
}
