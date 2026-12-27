import { ref, type Ref } from 'vue';
import { streamTokenRequest } from '../api/auth';
import { errorMessage } from '../api/http';
import type { LiveEvent } from '../api/types';

export type LiveStatus = 'offline' | 'connecting' | 'live' | 'reconnecting';

export interface LiveFeedItem extends LiveEvent {
  id: number;
}

export const LIVE_EVENT_NAMES = [
  'CLICK',
  'PAGELOAD',
  'CONVERSION_RECEIVED',
  'CONVERSION_ATTRIBUTED',
  'CONVERSION_REJECTED',
  'CONVERSION_REVERSED'
] as const;

const MAX_ITEMS = 100;
const RECONNECT_DELAY_MS = 2000;

/**
 * Keeps one EventSource open for the current program.
 *
 * EventSource cannot send an Authorization header, so each connection first
 * trades the login token for a one-minute stream ticket. When the connection
 * drops, the retry asks for a fresh ticket instead of reusing the old URL.
 */
export function useLiveStream(
  token: Readonly<Ref<string | null>>,
  program: Readonly<Ref<string | null>>
) {
  const items = ref<LiveFeedItem[]>([]);
  const status = ref<LiveStatus>('offline');
  const error = ref('');
  const connectedAt = ref<string | null>(null);

  let source: EventSource | null = null;
  let retryTimer: ReturnType<typeof setTimeout> | null = null;
  let generation = 0;
  let nextId = 1;

  function closeSource(): void {
    if (source) {
      source.close();
      source = null;
    }
  }

  function clearRetry(): void {
    if (retryTimer !== null) {
      clearTimeout(retryTimer);
      retryTimer = null;
    }
  }

  function scheduleRetry(gen: number): void {
    clearRetry();
    retryTimer = setTimeout(() => {
      retryTimer = null;
      if (gen === generation) void connect();
    }, RECONNECT_DELAY_MS);
  }

  function disconnect(): void {
    generation += 1;
    clearRetry();
    closeSource();
    status.value = 'offline';
  }

  async function connect(): Promise<void> {
    const gen = ++generation;
    clearRetry();
    closeSource();
    error.value = '';
    connectedAt.value = null;

    const loginToken = token.value;
    if (!loginToken) {
      status.value = 'offline';
      return;
    }
    status.value = items.value.length > 0 ? 'reconnecting' : 'connecting';

    let ticket: string;
    try {
      ticket = (await streamTokenRequest(loginToken)).token;
    } catch (failure) {
      if (gen !== generation) return;
      error.value = errorMessage(failure, 'Could not get a live feed ticket.');
      status.value = 'offline';
      scheduleRetry(gen);
      return;
    }
    if (gen !== generation) return;

    const params = new URLSearchParams({ token: ticket });
    if (program.value) params.set('program', program.value);
    const stream = new EventSource(`/api/v1/stream/events?${params.toString()}`);
    source = stream;

    // `source === stream` is true only while this connection is the current
    // one, so a late event from a socket we already closed is ignored.
    const isCurrent = () => gen === generation && source === stream;

    stream.onopen = () => {
      if (isCurrent()) status.value = 'live';
    };
    stream.onerror = () => {
      if (!isCurrent()) return;
      closeSource();
      status.value = 'reconnecting';
      scheduleRetry(gen);
    };

    stream.addEventListener('ready', (message) => {
      if (!isCurrent()) return;
      status.value = 'live';
      try {
        const payload = JSON.parse((message as MessageEvent).data) as { connectedAt?: string };
        connectedAt.value = payload.connectedAt ?? null;
      } catch {
        connectedAt.value = null;
      }
    });

    for (const name of LIVE_EVENT_NAMES) {
      stream.addEventListener(name, (message) => {
        if (!isCurrent()) return;
        let event: LiveEvent;
        try {
          event = JSON.parse((message as MessageEvent).data) as LiveEvent;
        } catch {
          return;
        }
        const item: LiveFeedItem = {
          id: nextId++,
          type: event.type || name,
          at: event.at ?? new Date().toISOString(),
          programId: event.programId ?? 0,
          data: event.data ?? {}
        };
        items.value = [item, ...items.value].slice(0, MAX_ITEMS);
      });
    }
  }

  function clear(): void {
    items.value = [];
  }

  return { items, status, error, connectedAt, connect, disconnect, clear };
}
