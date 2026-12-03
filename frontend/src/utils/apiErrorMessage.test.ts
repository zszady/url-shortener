import { describe, expect, it } from 'vitest';
import {
  ApiError,
  SERVER_ERROR_MESSAGE,
  SERVER_UNAVAILABLE_MESSAGE,
  UNEXPECTED_RESPONSE_MESSAGE,
} from '../api/shortUrlApi';
import {
  ALIAS_TAKEN_MESSAGE,
  CODE_GENERATION_MESSAGE,
  INVALID_ALIAS_API_MESSAGE,
  INVALID_EXPIRES_AT_API_MESSAGE,
  INVALID_URL_API_MESSAGE,
  RATE_LIMIT_MESSAGE,
  toDisplayError,
} from './apiErrorMessage';

describe('toDisplayError', () => {
  it.each([
    [400, 'The provided URL is invalid', INVALID_URL_API_MESSAGE],
    [503, 'Could not generate a unique code, please try again', CODE_GENERATION_MESSAGE],
    [500, 'An unexpected error occurred', SERVER_ERROR_MESSAGE],
    [404, "Short URL with code 'x' not found", SERVER_ERROR_MESSAGE],
  ])('maps ProblemDetail status %i to a Polish message with detail', (status, detail, message) => {
    expect(toDisplayError(new ApiError(status, 'Title', detail, [], 'problem'))).toEqual({ message, detail });
  });

  it.each([
    [0, SERVER_UNAVAILABLE_MESSAGE],
    [503, SERVER_UNAVAILABLE_MESSAGE],
    [500, SERVER_ERROR_MESSAGE],
    [201, UNEXPECTED_RESPONSE_MESSAGE],
  ])('shows client-generated message for status %i without detail', (status, message) => {
    expect(toDisplayError(new ApiError(status, '', message, [], 'client'))).toEqual({ message });
  });

  it('maps a 429 with Retry-After to a message with the number of seconds', () => {
    const error = new ApiError(429, 'Too Many Requests', 'Too many requests', [], 'problem', 59);

    expect(toDisplayError(error)).toEqual({
      message: 'Za dużo prób. Spróbuj ponownie za 59 s.',
      detail: 'Too many requests',
    });
  });

  it('maps a 429 without Retry-After to a generic rate limit message', () => {
    const error = new ApiError(429, 'Too Many Requests', 'Too many requests', [], 'problem');

    expect(toDisplayError(error)).toEqual({ message: RATE_LIMIT_MESSAGE, detail: 'Too many requests' });
  });

  it('maps a 429 without ProblemDetail to the rate limit message without a detail', () => {
    const error = new ApiError(429, '', SERVER_ERROR_MESSAGE, [], 'client', 30);

    expect(toDisplayError(error)).toEqual({ message: 'Za dużo prób. Spróbuj ponownie za 30 s.' });
  });

  it('maps a 400 with an alias field error to an alias message', () => {
    const error = new ApiError(400, 'Bad Request', 'Validation failed', [{ field: 'alias', message: 'bad' }], 'problem');

    expect(toDisplayError(error)).toEqual({ message: INVALID_ALIAS_API_MESSAGE, detail: 'Validation failed', field: 'alias' });
  });

  it('maps a reserved alias (400 with an alias field error) to the alias field', () => {
    const error = new ApiError(
      400,
      'Bad Request',
      'This alias is reserved',
      [{ field: 'alias', message: 'This alias is reserved' }],
      'problem',
    );

    expect(toDisplayError(error)).toMatchObject({ message: INVALID_ALIAS_API_MESSAGE, field: 'alias' });
  });

  it('maps a taken alias (409) to the alias field', () => {
    const error = new ApiError(409, 'Conflict', 'Alias is already taken', [], 'problem');

    expect(toDisplayError(error)).toEqual({ message: ALIAS_TAKEN_MESSAGE, detail: 'Alias is already taken', field: 'alias' });
  });

  it('maps a 400 with only expiresAt field errors to a field-bound expiration message', () => {
    const error = new ApiError(
      400,
      'Bad Request',
      'The provided expiration date is invalid',
      [{ field: 'expiresAt', message: 'Expiration date must be in the future' }],
      'problem',
    );

    expect(toDisplayError(error)).toEqual({
      message: INVALID_EXPIRES_AT_API_MESSAGE,
      detail: 'The provided expiration date is invalid',
      field: 'expiresAt',
    });
  });

  it('keeps the global URL message when url and expiresAt are both invalid', () => {
    const error = new ApiError(
      400,
      'Bad Request',
      'The provided URL is invalid',
      [
        { field: 'url', message: 'bad url' },
        { field: 'expiresAt', message: 'Expiration date must be in the future' },
      ],
      'problem',
    );

    expect(toDisplayError(error)).toEqual({ message: INVALID_URL_API_MESSAGE, detail: 'The provided URL is invalid' });
  });

  it('keeps the URL message when both url and alias fields are invalid', () => {
    const error = new ApiError(
      400,
      'Bad Request',
      'The provided URL is invalid',
      [
        { field: 'alias', message: 'bad alias' },
        { field: 'url', message: 'bad url' },
      ],
      'problem',
    );

    expect(toDisplayError(error)).toEqual({
      message: INVALID_URL_API_MESSAGE,
      detail: 'The provided URL is invalid',
    });
  });

  it('falls back to a generic message for non-API errors', () => {
    expect(toDisplayError(new Error('boom'))).toEqual({ message: UNEXPECTED_RESPONSE_MESSAGE });
  });
});
