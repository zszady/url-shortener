import { ApiError, SERVER_ERROR_MESSAGE, UNEXPECTED_RESPONSE_MESSAGE } from '../api/shortUrlApi';

export type DisplayError = {
  message: string;
  detail?: string;
  /** Set when the message belongs next to a specific form field instead of the global alert. */
  field?: FormField;
};

/** Form fields that can display a server error next to themselves. */
export type FormField = 'alias' | 'expiresAt';

export const INVALID_URL_API_MESSAGE = 'Podany adres jest nieprawidłowy.';
export const CODE_GENERATION_MESSAGE = 'Nie udało się wygenerować kodu, spróbuj ponownie.';
export const ALIAS_TAKEN_MESSAGE = 'Ten alias jest już zajęty, wybierz inny.';
export const INVALID_ALIAS_API_MESSAGE = 'Podany alias jest niedozwolony, wybierz inny.';
export const INVALID_EXPIRES_AT_API_MESSAGE = 'Podana data wygaśnięcia jest nieprawidłowa.';
export const RATE_LIMIT_MESSAGE = 'Za dużo prób. Spróbuj ponownie za chwilę.';

function rateLimitMessage(retryAfterSeconds: number | undefined): string {
  return retryAfterSeconds === undefined
    ? RATE_LIMIT_MESSAGE
    : `Za dużo prób. Spróbuj ponownie za ${retryAfterSeconds} s.`;
}

const STATUS_MESSAGES: Record<number, string> = {
  400: INVALID_URL_API_MESSAGE,
  503: CODE_GENERATION_MESSAGE,
};

const FIELD_MESSAGES: Record<FormField, string> = {
  alias: INVALID_ALIAS_API_MESSAGE,
  expiresAt: INVALID_EXPIRES_AT_API_MESSAGE,
};

function isFormField(value: string): value is FormField {
  return value in FIELD_MESSAGES;
}

function singleErrorField(error: ApiError): FormField | null {
  const [first] = error.errors;
  if (!first || !isFormField(first.field) || !error.errors.every((e) => e.field === first.field)) {
    return null;
  }
  return first.field;
}

/** Turns any error into a Polish message, keeping the English server `detail` as a supplement (R-10). */
export function toDisplayError(error: unknown): DisplayError {
  if (!(error instanceof ApiError)) {
    return { message: UNEXPECTED_RESPONSE_MESSAGE };
  }
  // The status alone is enough here, so 429 is recognised even without a ProblemDetail body.
  if (error.status === 429) {
    const message = rateLimitMessage(error.retryAfterSeconds);
    return error.source === 'problem' ? { message, detail: error.detail } : { message };
  }
  // Client-generated messages are already in Polish.
  if (error.source === 'client') {
    return { message: error.detail };
  }
  // Only a conflict on the alias can return 409 (no "errors" in the body).
  if (error.status === 409) {
    return { message: ALIAS_TAKEN_MESSAGE, detail: error.detail, field: 'alias' };
  }
  // Same rule as the backend: a field message only when every field error concerns that one field.
  if (error.status === 400) {
    const field = singleErrorField(error);
    if (field) {
      return { message: FIELD_MESSAGES[field], detail: error.detail, field };
    }
  }
  return {
    message: STATUS_MESSAGES[error.status] ?? SERVER_ERROR_MESSAGE,
    detail: error.detail,
  };
}
