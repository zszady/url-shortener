export type CreateShortUrlRequest = {
  url: string;
  /** Omitted (not an empty string) when the backend should generate the code. */
  alias?: string;
  /** ISO-8601 with a zone; omitted (not an empty string) when the link should never expire. */
  expiresAt?: string;
};

export type ShortUrlResponse = {
  code: string;
  shortUrl: string;
  originalUrl: string;
  createdAt: string;
  expiresAt: string | null;
};

export type ShortUrlDetails = ShortUrlResponse & {
  clickCount: number;
};

export type FieldError = {
  field: string;
  message: string;
};

export type ProblemDetail = {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  errors?: FieldError[];
};

export const SERVER_UNAVAILABLE_MESSAGE = 'Serwer jest niedostępny, spróbuj ponownie';
export const SERVER_ERROR_MESSAGE = 'Wystąpił błąd serwera, spróbuj ponownie';
export const UNEXPECTED_RESPONSE_MESSAGE = 'Nieoczekiwana odpowiedź serwera, spróbuj ponownie';

const UNAVAILABLE_STATUSES = [0, 502, 503, 504];

/** `problem`: built from the server's ProblemDetail; `client`: generic message created by this client. */
export type ApiErrorSource = 'problem' | 'client';

export class ApiError extends Error {
  readonly status: number;
  readonly title: string;
  readonly detail: string;
  readonly errors: FieldError[];
  readonly source: ApiErrorSource;
  /** Positive whole seconds from the `Retry-After` header; undefined when missing or not a valid number. */
  readonly retryAfterSeconds?: number;

  constructor(
    status: number,
    title: string,
    detail: string,
    errors: FieldError[],
    source: ApiErrorSource,
    retryAfterSeconds?: number,
  ) {
    super(detail);
    this.name = 'ApiError';
    this.status = status;
    this.title = title;
    this.detail = detail;
    this.errors = errors;
    this.source = source;
    this.retryAfterSeconds = retryAfterSeconds;
  }
}

const BASE_PATH = '/api/urls';

export async function createShortUrl({ url, alias, expiresAt }: CreateShortUrlRequest): Promise<ShortUrlResponse> {
  const payload: CreateShortUrlRequest = { url };
  if (alias) {
    payload.alias = alias;
  }
  if (expiresAt) {
    payload.expiresAt = expiresAt;
  }
  const { status, body } = await request(BASE_PATH, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
    body: JSON.stringify(payload),
  });
  if (!isShortUrlResponse(body)) {
    throw unexpectedResponseError(status);
  }
  return body;
}

export async function getShortUrl(code: string): Promise<ShortUrlDetails> {
  const { status, body } = await request(`${BASE_PATH}/${encodeURIComponent(code)}`, {
    headers: { Accept: 'application/json' },
  });
  if (!isShortUrlDetails(body)) {
    throw unexpectedResponseError(status);
  }
  return body;
}

async function request(path: string, init: RequestInit): Promise<{ status: number; body: unknown }> {
  let response: Response;
  try {
    response = await fetch(path, init);
  } catch {
    // fetch rejects only on network failures (backend down, offline).
    throw unavailableError(0);
  }

  const body = await readJson(response);
  if (!response.ok) {
    throw toApiError(response.status, body, parseRetryAfter(response.headers.get('Retry-After')));
  }
  return { status: response.status, body };
}

async function readJson(response: Response): Promise<unknown> {
  const contentType = response.headers.get('Content-Type') ?? '';
  if (!/^application\/(problem\+)?json\b/i.test(contentType)) {
    return undefined;
  }
  try {
    return await response.json();
  } catch {
    return undefined;
  }
}

/** Only the delay-seconds form is supported; the HTTP-date form (which our backend does not send) is ignored. */
function parseRetryAfter(value: string | null): number | undefined {
  const trimmed = value?.trim() ?? '';
  if (!/^\d+$/.test(trimmed)) {
    return undefined;
  }
  const seconds = Number(trimmed);
  return seconds > 0 ? seconds : undefined;
}

function toApiError(status: number, body: unknown, retryAfterSeconds: number | undefined): ApiError {
  if (!isRecord(body) || typeof body.detail !== 'string' || body.detail.trim() === '') {
    // Not a ProblemDetail, e.g. HTML from the Vite proxy when the backend is down.
    return UNAVAILABLE_STATUSES.includes(status)
      ? unavailableError(status)
      : new ApiError(status, '', SERVER_ERROR_MESSAGE, [], 'client', retryAfterSeconds);
  }
  const title = typeof body.title === 'string' ? body.title : '';
  const errors = Array.isArray(body.errors) ? body.errors.filter(isFieldError) : [];
  return new ApiError(status, title, body.detail, errors, 'problem', retryAfterSeconds);
}

function unavailableError(status: number): ApiError {
  return new ApiError(status, 'Service Unavailable', SERVER_UNAVAILABLE_MESSAGE, [], 'client');
}

function unexpectedResponseError(status: number): ApiError {
  return new ApiError(status, 'Unexpected Response', UNEXPECTED_RESPONSE_MESSAGE, [], 'client');
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function isFieldError(value: unknown): value is FieldError {
  return isRecord(value) && typeof value.field === 'string' && typeof value.message === 'string';
}

function isShortUrlResponse(value: unknown): value is ShortUrlResponse {
  return (
    isRecord(value) &&
    typeof value.code === 'string' &&
    typeof value.shortUrl === 'string' &&
    typeof value.originalUrl === 'string' &&
    typeof value.createdAt === 'string' &&
    (value.expiresAt === null || typeof value.expiresAt === 'string')
  );
}

function isShortUrlDetails(value: unknown): value is ShortUrlDetails {
  return isRecord(value) && typeof value.clickCount === 'number' && isShortUrlResponse(value);
}
