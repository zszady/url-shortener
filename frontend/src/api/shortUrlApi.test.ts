import { describe, expect, it, vi } from 'vitest';
import {
  ApiError,
  SERVER_ERROR_MESSAGE,
  SERVER_UNAVAILABLE_MESSAGE,
  UNEXPECTED_RESPONSE_MESSAGE,
  createShortUrl,
  getShortUrl,
  type ShortUrlDetails,
  type ShortUrlResponse,
} from './shortUrlApi';

const created: ShortUrlResponse = {
  code: 'aB3xY9k',
  shortUrl: 'http://localhost:8080/aB3xY9k',
  originalUrl: 'https://example.com/path?param=1',
  createdAt: '2026-11-30T12:00:00Z',
  expiresAt: null,
};

const details: ShortUrlDetails = { ...created, clickCount: 42, expiresAt: null };

function jsonResponse(body: unknown, status: number, contentType = 'application/json'): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': contentType } });
}

function problem(
  status: number,
  title: string,
  detail: string,
  extra: Record<string, unknown> = {},
): Response {
  return jsonResponse(
    { type: 'about:blank', title, status, detail, instance: '/api/urls', ...extra },
    status,
    'application/problem+json',
  );
}

async function catchApiError(promise: Promise<unknown>): Promise<ApiError> {
  const error = await promise.then(
    () => undefined,
    (e: unknown) => e,
  );
  if (!(error instanceof ApiError)) {
    throw new Error('Expected ApiError to be thrown');
  }
  return error;
}

describe('createShortUrl', () => {
  it('posts the url as JSON to a relative path and returns the created link', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(created, 201));

    await expect(createShortUrl({ url: 'https://example.com/path?param=1' })).resolves.toEqual(created);

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({ url: 'https://example.com/path?param=1' }),
        headers: expect.objectContaining({ 'Content-Type': 'application/json' }),
      }),
    );
  });

  it('sends the alias when provided', async () => {
    const fetchMock = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValue(jsonResponse({ ...created, code: 'moj-link' }, 201));

    await expect(createShortUrl({ url: 'https://example.com', alias: 'moj-link' })).resolves.toMatchObject({
      code: 'moj-link',
    });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({ body: JSON.stringify({ url: 'https://example.com', alias: 'moj-link' }) }),
    );
  });

  it('sends expiresAt when provided and returns it from the response', async () => {
    const expiresAt = '2027-01-01T00:00:00.000Z';
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse({ ...created, expiresAt }, 201));

    await expect(createShortUrl({ url: 'https://example.com', expiresAt })).resolves.toMatchObject({ expiresAt });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({ body: JSON.stringify({ url: 'https://example.com', expiresAt }) }),
    );
  });

  it('omits an empty expiresAt from the request body', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(created, 201));

    await createShortUrl({ url: 'https://example.com', expiresAt: '' });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({ body: JSON.stringify({ url: 'https://example.com' }) }),
    );
  });

  it('omits an empty alias from the request body', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(created, 201));

    await createShortUrl({ url: 'https://example.com', alias: '' });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({ body: JSON.stringify({ url: 'https://example.com' }) }),
    );
  });

  it('throws ApiError with status 409 when the alias is taken', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(problem(409, 'Conflict', 'Alias is already taken'));

    const error = await catchApiError(createShortUrl({ url: 'https://example.com', alias: 'moj-link' }));

    expect(error.status).toBe(409);
    expect(error.detail).toBe('Alias is already taken');
    expect(error.source).toBe('problem');
  });

  it('throws ApiError with detail and field errors on 400 ProblemDetail', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      problem(400, 'Bad Request', 'The provided URL is invalid', {
        errors: [{ field: 'url', message: 'URL must not be blank' }],
      }),
    );

    const error = await catchApiError(createShortUrl({ url: '' }));

    expect(error.status).toBe(400);
    expect(error.title).toBe('Bad Request');
    expect(error.detail).toBe('The provided URL is invalid');
    expect(error.errors).toEqual([{ field: 'url', message: 'URL must not be blank' }]);
  });

  it('throws ApiError with a generic message on network failure', async () => {
    vi.spyOn(globalThis, 'fetch').mockRejectedValue(new TypeError('Failed to fetch'));

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(0);
    expect(error.detail).toBe(SERVER_UNAVAILABLE_MESSAGE);
  });

  it('throws ApiError with a generic message on a non-JSON error response', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response('<html>Bad Gateway</html>', { status: 502, headers: { 'Content-Type': 'text/html' } }),
    );

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(502);
    expect(error.detail).toBe(SERVER_UNAVAILABLE_MESSAGE);
  });

  it('marks a 503 HTML response as a client-generated error', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response('<html>Service Unavailable</html>', { status: 503, headers: { 'Content-Type': 'text/html' } }),
    );

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(503);
    expect(error.source).toBe('client');
  });

  it('marks a 503 ProblemDetail response as a server problem', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ status: 503, detail: 'Could not generate a unique code, please try again' }), {
        status: 503,
        headers: { 'Content-Type': 'application/problem+json' },
      }),
    );

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(503);
    expect(error.source).toBe('problem');
  });

  it('reads Retry-After from a 429 ProblemDetail response', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({ title: 'Too Many Requests', status: 429, detail: 'Too many requests, please try again later' }),
        { status: 429, headers: { 'Content-Type': 'application/problem+json', 'Retry-After': '59' } },
      ),
    );

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(429);
    expect(error.source).toBe('problem');
    expect(error.detail).toBe('Too many requests, please try again later');
    expect(error.retryAfterSeconds).toBe(59);
  });

  it('leaves retryAfterSeconds undefined when Retry-After is missing', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(problem(429, 'Too Many Requests', 'Too many requests'));

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.retryAfterSeconds).toBeUndefined();
  });

  it.each(['0', '-5', '1.5', 'abc', '', 'Wed, 21 Oct 2026 07:28:00 GMT'])(
    'ignores an invalid Retry-After value %j',
    async (value) => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValue(
        new Response(JSON.stringify({ status: 429, detail: 'Too many requests' }), {
          status: 429,
          headers: { 'Content-Type': 'application/problem+json', 'Retry-After': value },
        }),
      );

      const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

      expect(error.retryAfterSeconds).toBeUndefined();
    },
  );

  it('throws ApiError with a generic server error message when the error JSON is malformed', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response('{broken', { status: 500, headers: { 'Content-Type': 'application/problem+json' } }),
    );

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(500);
    expect(error.detail).toBe(SERVER_ERROR_MESSAGE);
  });

  it('throws ApiError with a generic server error message on 500 without ProblemDetail', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response('Internal error', { status: 500, headers: { 'Content-Type': 'text/plain' } }),
    );

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(500);
    expect(error.detail).toBe(SERVER_ERROR_MESSAGE);
  });

  it('throws ApiError with a generic server error message when error JSON has no detail', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse({ title: 'Bad Request' }, 400));

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(400);
    expect(error.detail).toBe(SERVER_ERROR_MESSAGE);
  });

  it('throws ApiError with the real status when a successful response has an unexpected shape', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse({ foo: 'bar' }, 201));

    const error = await catchApiError(createShortUrl({ url: 'https://example.com' }));

    expect(error.status).toBe(201);
    expect(error.title).toBe('Unexpected Response');
    expect(error.detail).toBe(UNEXPECTED_RESPONSE_MESSAGE);
  });
});

describe('getShortUrl', () => {
  it('fetches details by code and returns them', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(details, 200));

    await expect(getShortUrl('aB3xY9k')).resolves.toEqual(details);

    expect(fetchMock).toHaveBeenCalledWith('/api/urls/aB3xY9k', expect.anything());
  });

  it('throws ApiError with detail on 404', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(problem(404, 'Not Found', "Short URL with code 'nope' not found"));

    const error = await catchApiError(getShortUrl('nope'));

    expect(error.status).toBe(404);
    expect(error.detail).toBe("Short URL with code 'nope' not found");
  });

  it('encodes the code in the path', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(details, 200));

    await getShortUrl('a/b?c');

    expect(fetchMock).toHaveBeenCalledWith('/api/urls/a%2Fb%3Fc', expect.anything());
  });
});
