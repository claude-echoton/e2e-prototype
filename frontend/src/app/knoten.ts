import { Component, input, output } from '@angular/core';
import { BaumKnoten, Szenario } from './szenario';

@Component({
  selector: 'app-knoten',
  templateUrl: './knoten.html',
})
export class Knoten {
  readonly knoten = input.required<BaumKnoten[]>();
  readonly gewaehlt = input<Szenario | undefined>();
  readonly wahl = output<Szenario>();
}
