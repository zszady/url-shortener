/** Same upper bound as the backend (R-1). */
export const MAX_EXPIRES_AT_MS = Date.parse('9999-12-31T23:59:59Z');

export const INVALID_EXPIRES_AT_MESSAGE = 'Podaj poprawną datę i godzinę wygaśnięcia.';
export const PAST_EXPIRES_AT_MESSAGE = 'Data wygaśnięcia musi być w przyszłości.';
export const TOO_LATE_EXPIRES_AT_MESSAGE = 'Data wygaśnięcia nie może być późniejsza niż 31.12.9999 23:59:59 UTC.';

/** `expiresAt: undefined` means the field was left empty and the link never expires. */
export type ExpiresAtValidationResult = { ok: true; expiresAt: string | undefined } | { ok: false; message: string };

/**
 * Validates a `datetime-local` value (local time, no zone) and converts it to an ISO-8601 UTC string,
 * because the backend rejects values without a zone.
 */
export function validateExpiresAt(input: string, now: number = Date.now()): ExpiresAtValidationResult {
  if (input.trim() === '') {
    return { ok: true, expiresAt: undefined };
  }
  const time = parseDateTimeLocal(input);
  if (time === null) {
    return { ok: false, message: INVALID_EXPIRES_AT_MESSAGE };
  }
  if (time <= now) {
    return { ok: false, message: PAST_EXPIRES_AT_MESSAGE };
  }
  if (time > MAX_EXPIRES_AT_MS) {
    return { ok: false, message: TOO_LATE_EXPIRES_AT_MESSAGE };
  }
  return { ok: true, expiresAt: new Date(time).toISOString() };
}

const DATE_TIME_LOCAL_PATTERN = /^(\d{4,})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,3}))?)?$/;

/**
 * Parses a `datetime-local` value as local time. `new Date(string)` is not enough because browsers
 * emit 5-digit years (e.g. `10000-01-01T00:00`) that the Date string parser does not accept.
 */
function parseDateTimeLocal(input: string): number | null {
  const match = DATE_TIME_LOCAL_PATTERN.exec(input.trim());
  if (!match) {
    return null;
  }
  const [year, month, day, hours, minutes, seconds] = match.slice(1, 7).map((part) => Number(part ?? 0));
  // ".5" means 500 ms, so the fraction is right-padded before converting.
  const millis = Number((match[7] ?? '').padEnd(3, '0'));
  const date = new Date(0);
  // setFullYear (unlike the Date constructor) does not map years 0-99 to 1900-1999.
  date.setFullYear(year, month - 1, day);
  date.setHours(hours, minutes, seconds, millis);
  // Rejects parts that do not exist and were rolled over: 2027-02-31, but also a local time skipped
  // by a DST change (2027-03-28T02:30 in Europe/Warsaw becomes 03:30).
  if (
    date.getFullYear() !== year ||
    date.getMonth() !== month - 1 ||
    date.getDate() !== day ||
    date.getHours() !== hours ||
    date.getMinutes() !== minutes
  ) {
    return null;
  }
  return date.getTime();
}

/** Formats a timestamp as `YYYY-MM-DDTHH:mm` in local time, the format `datetime-local` expects for `min`. */
export function toDateTimeLocalValue(time: number): string {
  const date = new Date(time);
  const pad = (n: number) => String(n).padStart(2, '0');
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}` +
    `T${pad(date.getHours())}:${pad(date.getMinutes())}`
  );
}
