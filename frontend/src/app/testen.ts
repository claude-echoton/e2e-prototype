import { EVENT_SOURCE_FACTORY } from './lauf.service';

/** Tests senden Ereignisse per `senden`. */
export class FakeEventSource {
  static alle: FakeEventSource[] = [];

  geschlossen = false;
  onerror: (() => void) | null = null;
  private readonly hoerer = new Map<string, ((e: MessageEvent<string>) => void)[]>();

  constructor(readonly url: string) {
    FakeEventSource.alle.push(this);
  }

  addEventListener(typ: string, fn: (e: MessageEvent<string>) => void): void {
    this.hoerer.set(typ, [...(this.hoerer.get(typ) ?? []), fn]);
  }

  close(): void {
    this.geschlossen = true;
  }

  senden(typ: string, daten: object): void {
    for (const fn of this.hoerer.get(typ) ?? []) {
      fn({ data: JSON.stringify(daten) } as MessageEvent<string>);
    }
  }
}

export function fakeEventSourceBereitstellen() {
  FakeEventSource.alle = [];
  return { provide: EVENT_SOURCE_FACTORY, useValue: (url: string) => new FakeEventSource(url) };
}
