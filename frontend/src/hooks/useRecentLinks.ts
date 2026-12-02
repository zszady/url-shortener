import { useCallback, useEffect, useRef, useState } from 'react';
import type { ShortUrlResponse } from '../api/shortUrlApi';

/** Only the fields the list needs; versioned key lets a future format change ignore old data. */
export type RecentLink = Pick<ShortUrlResponse, 'code' | 'shortUrl' | 'originalUrl' | 'createdAt' | 'expiresAt'>;

export const RECENT_LINKS_KEY = 'urlShortener.recentLinks.v1';
export const RECENT_LINKS_LIMIT = 20;

/** Only http(s) URLs may end up in an `href`; anything else (javascript:, data:) is rejected. */
function isHttpUrl(value: string): boolean {
  try {
    const { protocol } = new URL(value);
    return protocol === 'http:' || protocol === 'https:';
  } catch {
    return false;
  }
}

function isRecentLink(value: unknown): value is RecentLink {
  return (
    typeof value === 'object' &&
    value !== null &&
    'code' in value &&
    typeof value.code === 'string' &&
    'shortUrl' in value &&
    typeof value.shortUrl === 'string' &&
    isHttpUrl(value.shortUrl) &&
    'originalUrl' in value &&
    typeof value.originalUrl === 'string' &&
    'createdAt' in value &&
    typeof value.createdAt === 'string' &&
    'expiresAt' in value &&
    (value.expiresAt === null || typeof value.expiresAt === 'string')
  );
}

function toRecentLink({ code, shortUrl, originalUrl, createdAt, expiresAt }: RecentLink): RecentLink {
  return { code, shortUrl, originalUrl, createdAt, expiresAt };
}

/** Reads the list; any problem (no storage, bad JSON, wrong shape) yields an empty or filtered list. */
export function readRecentLinks(): RecentLink[] {
  try {
    const raw = window.localStorage.getItem(RECENT_LINKS_KEY);
    if (raw === null) {
      return [];
    }
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) {
      return [];
    }
    const seen = new Set<string>();
    const links: RecentLink[] = [];
    for (const item of parsed) {
      if (isRecentLink(item) && !seen.has(item.code)) {
        seen.add(item.code);
        links.push(toRecentLink(item));
      }
    }
    return links.slice(0, RECENT_LINKS_LIMIT);
  } catch {
    return [];
  }
}

function writeRecentLinks(links: RecentLink[]) {
  try {
    if (links.length === 0) {
      window.localStorage.removeItem(RECENT_LINKS_KEY);
    } else {
      window.localStorage.setItem(RECENT_LINKS_KEY, JSON.stringify(links));
    }
  } catch {
    // Storage full or blocked (e.g. private mode): the list still works for this session.
  }
}

export function useRecentLinks() {
  // Lazy initializer: storage is read once on mount, no effect and no empty first render.
  const [links, setLinks] = useState<RecentLink[]>(readRecentLinks);

  // Source of truth for handlers: callbacks captured before an `await` must not resurrect a stale list.
  const latestRef = useRef(links);

  const update = useCallback((next: RecentLink[]) => {
    latestRef.current = next;
    setLinks(next);
  }, []);

  // Keep other tabs in sync; the `storage` event fires only in tabs that did not make the change.
  useEffect(() => {
    function handleStorage(event: StorageEvent) {
      if (event.key === RECENT_LINKS_KEY || event.key === null) {
        update(readRecentLinks());
      }
    }
    window.addEventListener('storage', handleStorage);
    return () => window.removeEventListener('storage', handleStorage);
  }, [update]);

  // Writes happen in event handlers, not in effects or state updaters, so StrictMode cannot duplicate them.
  const add = useCallback(
    (link: RecentLink) => {
      const current = latestRef.current;
      const next = [toRecentLink(link), ...current.filter((l) => l.code !== link.code)].slice(0, RECENT_LINKS_LIMIT);
      update(next);
      writeRecentLinks(next);
    },
    [update],
  );

  const clear = useCallback(() => {
    update([]);
    writeRecentLinks([]);
  }, [update]);

  return { links, add, clear };
}
