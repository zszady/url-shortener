const dateFormatter = new Intl.DateTimeFormat('pl-PL', { dateStyle: 'medium', timeStyle: 'short' });

/** Formats an ISO-8601 instant from the API in the user's local time zone. */
export function formatDate(iso: string): string {
  const date = new Date(iso);
  // Intl throws RangeError for an invalid date; fall back to the raw value instead of crashing the UI.
  return Number.isNaN(date.getTime()) ? iso : dateFormatter.format(date);
}
