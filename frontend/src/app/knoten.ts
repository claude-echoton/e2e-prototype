import { DatePipe } from '@angular/common';
import { Component, input, output } from '@angular/core';
import { Lauf, STATUS_TEXT } from './lauf';
import { BaumKnoten, Szenario } from './szenario';

@Component({
  imports: [DatePipe],
  selector: 'app-knoten',
  templateUrl: './knoten.html',
})
export class Knoten {
  protected readonly statusText = STATUS_TEXT;

  readonly knoten = input.required<BaumKnoten[]>();
  readonly gewaehlt = input<Szenario | undefined>();
  readonly laeufe = input<Record<string, Lauf>>({});
  readonly wahl = output<Szenario>();
  readonly start = output<Szenario>();
  readonly datenStart = output<Szenario>();
}
