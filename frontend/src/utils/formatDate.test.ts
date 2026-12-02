import { describe, expect, it } from 'vitest';
import { formatDate } from './formatDate';

describe('formatDate', () => {
  it('formats a valid ISO date', () => {
    expect(formatDate('2026-12-01T10:00:00Z')).toContain('2026');
  });

  it('returns the raw value for an invalid date instead of throwing', () => {
    expect(formatDate('not-a-date')).toBe('not-a-date');
  });
});
