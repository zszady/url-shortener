import { act, renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { RECENT_LINKS_KEY, RECENT_LINKS_LIMIT, useRecentLinks, type RecentLink } from './useRecentLinks';

function link(code: string, extra: Partial<RecentLink> = {}): RecentLink {
  return {
    code,
    shortUrl: `http://localhost:8080/${code}`,
    originalUrl: `https://example.com/${code}`,
    createdAt: '2026-12-01T10:00:00Z',
    expiresAt: null,
    ...extra,
  };
}

const stored = (): unknown => JSON.parse(localStorage.getItem(RECENT_LINKS_KEY) ?? 'null');

beforeEach(() => {
  localStorage.clear();
});

describe('useRecentLinks', () => {
  it('starts empty when nothing is stored', () => {
    const { result } = renderHook(() => useRecentLinks());

    expect(result.current.links).toEqual([]);
  });

  it('saves added links newest first and reads them back after remount', () => {
    const first = renderHook(() => useRecentLinks());
    act(() => first.result.current.add(link('a')));
    act(() => first.result.current.add(link('b')));
    first.unmount();

    const { result } = renderHook(() => useRecentLinks());

    expect(result.current.links.map((l) => l.code)).toEqual(['b', 'a']);
  });

  it('stores only the needed fields', () => {
    const { result } = renderHook(() => useRecentLinks());
    const details = { ...link('a'), clickCount: 5 };

    act(() => result.current.add(details));

    expect(stored()).toEqual([link('a')]);
  });

  it('moves a re-added code to the top without duplicating it', () => {
    const { result } = renderHook(() => useRecentLinks());
    act(() => result.current.add(link('a')));
    act(() => result.current.add(link('b')));

    act(() => result.current.add(link('a', { originalUrl: 'https://example.com/new' })));

    expect(result.current.links.map((l) => l.code)).toEqual(['a', 'b']);
    expect(result.current.links[0].originalUrl).toBe('https://example.com/new');
  });

  it(`keeps at most ${RECENT_LINKS_LIMIT} links, dropping the oldest`, () => {
    const { result } = renderHook(() => useRecentLinks());

    for (let i = 0; i <= RECENT_LINKS_LIMIT; i++) {
      act(() => result.current.add(link(`c${i}`)));
    }

    expect(result.current.links).toHaveLength(RECENT_LINKS_LIMIT);
    expect(result.current.links[0].code).toBe(`c${RECENT_LINKS_LIMIT}`);
    expect(result.current.links.some((l) => l.code === 'c0')).toBe(false);
  });

  it('clears the list and the storage', () => {
    const { result } = renderHook(() => useRecentLinks());
    act(() => result.current.add(link('a')));

    act(() => result.current.clear());

    expect(result.current.links).toEqual([]);
    expect(localStorage.getItem(RECENT_LINKS_KEY)).toBeNull();
  });

  it.each([
    ['invalid JSON', '{broken json'],
    ['a non-array value', '{"code":"a"}'],
    ['null', 'null'],
  ])('returns an empty list for %s', (_, raw) => {
    localStorage.setItem(RECENT_LINKS_KEY, raw);

    const { result } = renderHook(() => useRecentLinks());

    expect(result.current.links).toEqual([]);
  });

  it('skips elements with a wrong shape, non-http short URLs and duplicate codes', () => {
    localStorage.setItem(
      RECENT_LINKS_KEY,
      JSON.stringify([link('a'), 42, null, { code: 'x' }, { ...link('b'), expiresAt: 7 }, link('j', { shortUrl: 'javascript:alert(1)' }), link('d', { shortUrl: 'data:text/html,<b>x</b>' }), link('n', { shortUrl: 'not a url' }), link('a'), link('c')]),
    );

    const { result } = renderHook(() => useRecentLinks());

    expect(result.current.links.map((l) => l.code)).toEqual(['a', 'c']);
  });

  it('works in memory when localStorage throws on every access', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('denied', 'SecurityError');
    });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new DOMException('full', 'QuotaExceededError');
    });

    const { result } = renderHook(() => useRecentLinks());
    act(() => result.current.add(link('a')));

    expect(result.current.links.map((l) => l.code)).toEqual(['a']);
  });

  it('works when localStorage is not available at all', () => {
    vi.stubGlobal('localStorage', undefined);

    const { result } = renderHook(() => useRecentLinks());
    act(() => result.current.add(link('a')));

    expect(result.current.links.map((l) => l.code)).toEqual(['a']);
  });

  it('picks up changes made in another tab', () => {
    const { result } = renderHook(() => useRecentLinks());

    act(() => {
      localStorage.setItem(RECENT_LINKS_KEY, JSON.stringify([link('z')]));
      window.dispatchEvent(new StorageEvent('storage', { key: RECENT_LINKS_KEY }));
    });

    expect(result.current.links.map((l) => l.code)).toEqual(['z']);
  });

  it('does not restore cleared links when a stale add runs after clear', () => {
    const { result } = renderHook(() => useRecentLinks());
    act(() => result.current.add(link('a')));
    const staleAdd = result.current.add;

    act(() => result.current.clear());
    act(() => staleAdd(link('b')));

    expect(result.current.links.map((l) => l.code)).toEqual(['b']);
    expect(stored()).toEqual([link('b')]);
  });

  it('keeps a link from another tab when a stale add runs after the storage event', () => {
    const { result } = renderHook(() => useRecentLinks());
    const staleAdd = result.current.add;

    act(() => {
      localStorage.setItem(RECENT_LINKS_KEY, JSON.stringify([link('z')]));
      window.dispatchEvent(new StorageEvent('storage', { key: RECENT_LINKS_KEY }));
    });
    act(() => staleAdd(link('b')));

    expect(result.current.links.map((l) => l.code)).toEqual(['b', 'z']);
    expect(stored()).toEqual([link('b'), link('z')]);
  });
});
