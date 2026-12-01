import { ComponentFixture } from '@angular/core/testing';
import { EVENT_SOURCE_FACTORY } from './run.service';

/** Test double for EventSource; use `emit` to simulate server events. */
export class FakeEventSource {
  static instances: FakeEventSource[] = [];

  closed = false;
  onerror: (() => void) | null = null;
  private readonly listeners = new Map<string, ((e: MessageEvent<string>) => void)[]>();

  constructor(readonly url: string) {
    FakeEventSource.instances.push(this);
  }

  addEventListener(type: string, fn: (e: MessageEvent<string>) => void): void {
    this.listeners.set(type, [...(this.listeners.get(type) ?? []), fn]);
  }

  close(): void {
    this.closed = true;
  }

  emit(type: string, data: object): void {
    for (const fn of this.listeners.get(type) ?? []) {
      fn({ data: JSON.stringify(data) } as MessageEvent<string>);
    }
  }
}

export function provideFakeEventSource() {
  FakeEventSource.instances = [];
  return { provide: EVENT_SOURCE_FACTORY, useValue: (url: string) => new FakeEventSource(url) };
}

/** Clicks the scenario button at `index` in the tree and re-renders. */
export function selectScenarioAt(fixture: ComponentFixture<unknown>, index = 0): void {
  const buttons = (fixture.nativeElement as HTMLElement).querySelectorAll('button.scenario');
  (buttons[index] as HTMLButtonElement).click();
  fixture.detectChanges();
}

/** Opens the tab whose label starts with `label` and waits until the view is stable. */
export async function openTabByLabel(fixture: ComponentFixture<unknown>, label: string): Promise<void> {
  const tabs = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('[role=tab]')) as HTMLElement[];
  const tab = tabs.find((t) => t.textContent?.trim().startsWith(label));
  if (!tab) {
    throw new Error(`Tab ${label} not found`);
  }
  tab.click();
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
}
