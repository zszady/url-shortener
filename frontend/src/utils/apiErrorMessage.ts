import { ApiError, SERVER_ERROR_MESSAGE, UNEXPECTED_RESPONSE_MESSAGE } from '../api/shortUrlApi';

export type DisplayError = {
  message: string;
  detail?: string;
};

export const INVALID_URL_API_MESSAGE = 'Podany adres jest nieprawidłowy.';
export const CODE_GENERATION_MESSAGE = 'Nie udało się wygenerować kodu, spróbuj ponownie.';
export const ALIAS_TAKEN_MESSAGE = 'Ten alias jest już zajęty, wybierz inny.';
export const INVALID_ALIAS_API_MESSAGE = 'Podany alias jest niedozwolony, wybierz inny.';

const STATUS_MESSAGES: Record<number, string> = {
  400: INVALID_URL_API_MESSAGE,
  409: ALIAS_TAKEN_MESSAGE,
  503: CODE_GENERATION_MESSAGE,
};

/** Turns any error into a Polish message, keeping the English server `detail` as a supplement (R-10). */
export function toDisplayError(error: unknown): DisplayError {
  if (!(error instanceof ApiError)) {
    return { message: UNEXPECTED_RESPONSE_MESSAGE };
  }
  // Client-generated messages are already in Polish.
  if (error.source === 'client') {
    return { message: error.detail };
  }
  // Same rule as the backend: alias message only when every field error concerns the alias.
  if (error.status === 400 && error.errors.length > 0 && error.errors.every((e) => e.field === 'alias')) {
    return { message: INVALID_ALIAS_API_MESSAGE, detail: error.detail };
  }
  return {
    message: STATUS_MESSAGES[error.status] ?? SERVER_ERROR_MESSAGE,
    detail: error.detail,
  };
}
