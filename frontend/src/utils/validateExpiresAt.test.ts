import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  INVALID_EXPIRES_AT_MESSAGE,
  MAX_EXPIRES_AT_MS,
  PAST_EXPIRES_AT_MESSAGE,
  TOO_LATE_EXPIRES_AT_MESSAGE,
  toDateTimeLocalValue,
  validateExpiresAt,
} from './validateExpiresAt';

const NOW = new Date(2026, 11, 2, 12, 30).getTime();

describe('validateExpiresAt', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(NOW);
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('treats an empty value as no expiration', () => {
    expect(validateExpiresAt('')).toEqual({ ok: true, expiresAt: undefined });
  });

  it('converts a future local value to an ISO-8601 UTC string', () => {
    const value = '2027-01-01T10:00';
    expect(validateExpiresAt(value)).toEqual({ ok: true, expiresAt: new Date(value).toISOString() });
  });

  it.each([
    ['in the past', '2026-12-01T12:00', PAST_EXPIRES_AT_MESSAGE],
    ['equal to now', '2026-12-02T12:30', PAST_EXPIRES_AT_MESSAGE],
    ['after the maximum', '10000-01-02T00:00', TOO_LATE_EXPIRES_AT_MESSAGE],
    ['not a date', 'jutro', INVALID_EXPIRES_AT_MESSAGE],
    ['with a year below 100', '0050-01-01T10:00', PAST_EXPIRES_AT_MESSAGE],
    ['with an overflowing day', '2027-02-31T10:00', INVALID_EXPIRES_AT_MESSAGE],
  ])('rejects a value %s', (_, value, message) => {
    expect(validateExpiresAt(value)).toEqual({ ok: false, message });
  });
});

describe('validateExpiresAt at the upper bound', () => {
  it('accepts the latest allowed minute and rejects the next one', () => {
    const latest = toDateTimeLocalValue(MAX_EXPIRES_AT_MS);
    const nextMinute = toDateTimeLocalValue(MAX_EXPIRES_AT_MS + 60_000);

    expect(validateExpiresAt(latest, NOW)).toMatchObject({ ok: true });
    expect(validateExpiresAt(nextMinute, NOW)).toEqual({ ok: false, message: TOO_LATE_EXPIRES_AT_MESSAGE });
  });
});

describe('validateExpiresAt across a DST change', () => {
  beforeEach(() => {
    // stubEnv writes process.env and Node re-reads TZ at runtime, so the test does not depend
    // on the machine's (or CI's UTC) zone.
    vi.stubEnv('TZ', 'Europe/Warsaw');
  });

  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it('rejects a local time skipped by the spring-forward change', () => {
    expect(validateExpiresAt('2027-03-28T02:30', NOW)).toEqual({ ok: false, message: INVALID_EXPIRES_AT_MESSAGE });
    expect(validateExpiresAt('2027-03-28T03:30', NOW)).toMatchObject({ ok: true });
  });
});

describe('toDateTimeLocalValue', () => {
  it('formats the local time with minute precision', () => {
    expect(toDateTimeLocalValue(new Date(2026, 0, 5, 7, 3, 59).getTime())).toBe('2026-01-05T07:03');
  });
});
