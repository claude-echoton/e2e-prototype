import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule } from '@angular/material/dialog';

/** Asks for confirmation before a scenario without undo is started; closes with `true` on confirmation. */
@Component({
  imports: [MatButtonModule, MatDialogModule],
  selector: 'app-confirm-start-dialog',
  template: `
    <h2 mat-dialog-title>Start bestätigen</h2>
    <mat-dialog-content>
      Dieses Szenario ist nicht rückbaubar: Die angelegten Daten bleiben nach dem Lauf in der Umgebung bestehen.
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button type="button" mat-button [mat-dialog-close]="false">Nicht starten</button>
      <button type="button" mat-flat-button [mat-dialog-close]="true">Trotzdem starten</button>
    </mat-dialog-actions>
  `,
})
export class ConfirmStartDialog {}
