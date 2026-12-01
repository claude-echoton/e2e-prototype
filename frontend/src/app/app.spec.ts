import { TestBed } from '@angular/core/testing';
import { App } from './app';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [App] }).compileComponents();
  });

  it('zeigt die Überschrift der Basis', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const dom = fixture.nativeElement as HTMLElement;
    expect(dom.querySelector('h1')?.textContent).toContain('Basis für fachliche Tests');
  });
});
