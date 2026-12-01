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
