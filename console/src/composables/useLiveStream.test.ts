import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ref } from 'vue';
import { jsonResponse, stubFetch } from '../test/helpers';
import { useLiveStream } from './useLiveStream';

class FakeEventSource {
  static instances: FakeEventSource[] = [];

  readonly url: string;
  closed = false;
  onopen: ((event: Event) => void) | null = null;
  onerror: ((event: Event) => void) | null = null;
  private listeners = new Map<string, ((event: MessageEvent) => void)[]>();

  constructor(url: string) {
    this.url = url;
    FakeEventSource.instances.push(this);
  }

  addEventListener(name: string, listener: (event: MessageEvent) => void): void {
    const existing = this.listeners.get(name) ?? [];
    existing.push(listener);
    this.listeners.set(name, existing);
  }

  emit(name: string, data: unknown): void {
    const event = { data: JSON.stringify(data) } as MessageEvent;
    for (const listener of this.listeners.get(name) ?? []) listener(event);
  }

  fail(): void {
    this.onerror?.(new Event('error'));
  }

  close(): void {
    this.closed = true;
  }
}

function streamTicket(token: string) {
  return { token, expiresAt: new Date(Date.now() + 60_000).toISOString(), expiresInSeconds: 60 };
}

beforeEach(() => {
  FakeEventSource.instances = [];
  vi.stubGlobal('EventSource', FakeEventSource);
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe('useLiveStream', () => {
  it('trades the login token for a ticket, connects with it and collects named events', async () => {
    const calls = stubFetch((call) =>
      jsonResponse(streamTicket(call.url.includes('stream-token') ? 'ticket-1' : 'unexpected'))
    );
    const token = ref<string | null>('login-token');
    const program = ref<string | null>('acme');
    const feed = useLiveStream(token, program);

    await feed.connect();

    expect(calls).toHaveLength(1);
    expect(calls[0].url).toBe('/api/v1/auth/stream-token');
    expect(calls[0].method).toBe('POST');
    expect(calls[0].headers.Authorization).toBe('Bearer login-token');

    expect(FakeEventSource.instances).toHaveLength(1);
    const source = FakeEventSource.instances[0];
    expect(source.url).toBe('/api/v1/stream/events?token=ticket-1&program=acme');
    expect(feed.status.value).toBe('connecting');

    source.onopen?.(new Event('open'));
    expect(feed.status.value).toBe('live');
    source.emit('ready', { connectedAt: '2026-12-27T10:00:00Z' });
    expect(feed.connectedAt.value).toBe('2026-12-27T10:00:00Z');

    source.emit('CLICK', {
      type: 'CLICK',
      at: '2026-12-27T10:00:01Z',
      programId: 1,
      data: { clickId: 'abc', partnerId: 7 }
    });
    source.emit('CONVERSION_ATTRIBUTED', {
      type: 'CONVERSION_ATTRIBUTED',
      at: '2026-12-27T10:00:05Z',
      programId: 1,
      data: { orderRef: 'ORD-1', partnerId: 7 }
    });

    expect(feed.items.value).toHaveLength(2);
    expect(feed.items.value[0].type).toBe('CONVERSION_ATTRIBUTED');
    expect(feed.items.value[1].type).toBe('CLICK');
    expect(feed.items.value[1].data.partnerId).toBe(7);
  });

  it('connects without a program filter when no program is selected yet', async () => {
    stubFetch(() => jsonResponse(streamTicket('ticket-all')));
    const feed = useLiveStream(ref('login-token'), ref(null));

    await feed.connect();

    expect(FakeEventSource.instances[0].url).toBe('/api/v1/stream/events?token=ticket-all');
  });

  it('does nothing when there is no login token', async () => {
    const calls = stubFetch(() => jsonResponse(streamTicket('unused')));
    const feed = useLiveStream(ref(null), ref('acme'));

    await feed.connect();

    expect(calls).toHaveLength(0);
    expect(FakeEventSource.instances).toHaveLength(0);
    expect(feed.status.value).toBe('offline');
  });

  it('asks for a fresh ticket after a dropped connection and ignores old sources', async () => {
    vi.useFakeTimers();
    let ticketCount = 0;
    stubFetch(() => jsonResponse(streamTicket(`ticket-${++ticketCount}`)));
    const feed = useLiveStream(ref('login-token'), ref('acme'));

    await feed.connect();
    const first = FakeEventSource.instances[0];
    first.onopen?.(new Event('open'));
    first.emit('CLICK', { type: 'CLICK', at: '2026-12-27T09:59:59Z', programId: 1, data: {} });
    expect(feed.items.value).toHaveLength(1);

    first.fail();
    expect(first.closed).toBe(true);
    expect(feed.status.value).toBe('reconnecting');
    // Events still arriving on the dead socket are ignored.
    first.emit('CLICK', { type: 'CLICK', at: '2026-12-27T10:00:00Z', programId: 1, data: {} });
    expect(feed.items.value).toHaveLength(1);

    await vi.advanceTimersByTimeAsync(2000);
    await vi.advanceTimersByTimeAsync(0);

    expect(ticketCount).toBe(2);
    expect(FakeEventSource.instances).toHaveLength(2);
    expect(FakeEventSource.instances[1].url).toBe('/api/v1/stream/events?token=ticket-2&program=acme');
    expect(feed.status.value).toBe('reconnecting');
  });

  it('reports a failed ticket request and retries later', async () => {
    vi.useFakeTimers();
    let attempts = 0;
    stubFetch(() => {
      attempts += 1;
      if (attempts === 1) return jsonResponse({ title: 'Forbidden', detail: 'Token expired.' }, 401);
      return jsonResponse(streamTicket('ticket-ok'));
    });
    const feed = useLiveStream(ref('login-token'), ref('acme'));

    await feed.connect();
    expect(feed.error.value).toBe('Token expired.');
    expect(feed.status.value).toBe('offline');

    await vi.advanceTimersByTimeAsync(2000);
    await vi.advanceTimersByTimeAsync(0);
    expect(attempts).toBe(2);
    expect(FakeEventSource.instances).toHaveLength(1);
  });

  it('closes the stream on disconnect and stops collecting events', async () => {
    stubFetch(() => jsonResponse(streamTicket('ticket-1')));
    const feed = useLiveStream(ref('login-token'), ref('acme'));
    await feed.connect();
    const source = FakeEventSource.instances[0];

    source.onopen?.(new Event('open'));
    feed.disconnect();

    expect(source.closed).toBe(true);
    expect(feed.status.value).toBe('offline');
    source.emit('CLICK', { type: 'CLICK', at: '2026-12-27T10:00:00Z', programId: 1, data: {} });
    expect(feed.items.value).toHaveLength(0);
  });

  it('keeps only the most recent 100 events and can be cleared', async () => {
    stubFetch(() => jsonResponse(streamTicket('ticket-1')));
    const feed = useLiveStream(ref('login-token'), ref(null));
    await feed.connect();
    const source = FakeEventSource.instances[0];

    for (let index = 0; index < 105; index++) {
      source.emit('CLICK', {
        type: 'CLICK',
        at: '2026-12-27T10:00:00Z',
        programId: 1,
        data: { n: index }
      });
    }

    expect(feed.items.value).toHaveLength(100);
    expect(feed.items.value[0].data.n).toBe(104);
    expect(feed.items.value[99].data.n).toBe(5);

    feed.clear();
    expect(feed.items.value).toHaveLength(0);
  });
});
