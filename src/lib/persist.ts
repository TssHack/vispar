import AsyncStorage from '@react-native-async-storage/async-storage';
import { useSyncExternalStore } from 'react';

export type PersistedStore<T> = {
  get: () => T;
  set: (next: T | ((prev: T) => T)) => void;
  subscribe: (listener: () => void) => () => void;
  /** Resolves once the saved value has been read from storage, or could not be. */
  ready: Promise<void>;
  /** Writes a pending change now instead of waiting for the debounce. A no-op when nothing is pending. */
  flush: () => Promise<void>;
  use: <S>(selector: (state: T) => S) => S;
};

const WRITE_DELAY_MS = 150;
const registry = new Set<() => Promise<void>>();

/** Flushes every store's pending write. Called when the app goes to the background or the page is hidden. */
export function flushAllStores(): Promise<void[]> {
  return Promise.all([...registry].map((flush) => flush()));
}

/**
 * Small global store backed by AsyncStorage. `migrate` receives whatever was saved before
 * (possibly from an older app version) and must return a complete value.
 *
 * Nothing is written before the saved value was read: a change made earlier is applied on top of what was
 * saved, and one made after a failed read tries the read again and stays in memory if that fails too. A
 * value that cannot be parsed is first copied to `<key>.damaged`.
 */
export function createPersistedStore<T>(key: string, initial: T, migrate: (saved: unknown) => T = (s) => ({ ...initial, ...(s as object) })): PersistedStore<T> {
  let state = initial;
  const listeners = new Set<() => void>();
  const emit = () => listeners.forEach((l) => l());
  let writeTimer: ReturnType<typeof setTimeout> | null = null;
  /** Changes made while the saved value is unknown, or null once it was read. */
  let early: ((prev: T) => T)[] | null = [];
  let reading: Promise<void> | null = null;

  const read = async () => {
    const raw = await AsyncStorage.getItem(key);
    let saved = initial;
    if (raw) {
      try {
        saved = migrate(JSON.parse(raw));
      } catch {
        await AsyncStorage.setItem(`${key}.damaged`, raw);
      }
    }
    state = (early ?? []).reduce((value, change) => change(value), saved);
    early = null;
    emit();
  };
  /** Reads the saved value unless that has been done. Calls at the same time share one read. */
  const load = (): Promise<void> => {
    if (!early) return Promise.resolve();
    reading ??= read()
      .catch(() => {})
      .finally(() => {
        reading = null;
      });
    return reading;
  };

  const write = async () => {
    await load();
    if (early) return; // still unreadable: what is stored may be fine, so leave it alone
    await AsyncStorage.setItem(key, JSON.stringify(state)).catch(() => {});
  };

  const persist = () => {
    if (writeTimer) clearTimeout(writeTimer);
    writeTimer = setTimeout(() => {
      writeTimer = null;
      void write();
    }, WRITE_DELAY_MS);
  };

  const flush = async () => {
    if (!writeTimer) return; // nothing pending: do not overwrite storage with an unchanged (or not yet loaded) value
    clearTimeout(writeTimer);
    writeTimer = null;
    await write();
  };

  const ready = load();

  const store: PersistedStore<T> = {
    get: () => state,
    set: (next) => {
      const change = typeof next === 'function' ? (next as (p: T) => T) : () => next;
      state = change(state);
      early?.push(change);
      emit();
      persist();
    },
    subscribe: (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    ready,
    flush,
    use: (selector) =>
      // eslint-disable-next-line react-hooks/rules-of-hooks
      useSyncExternalStore(store.subscribe, () => selector(state), () => selector(state)),
  };
  registry.add(flush);
  return store;
}
