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
  INVALID_URL_API_MESSAGE,
  toDisplayError,
} from './apiErrorMessage';

describe('toDisplayError', () => {
  it.each([
    [400, 'The provided URL is invalid', INVALID_URL_API_MESSAGE],
    [409, 'Alias is already taken', ALIAS_TAKEN_MESSAGE],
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

  it('maps a 400 with an alias field error to an alias message', () => {
    const error = new ApiError(400, 'Bad Request', 'Validation failed', [{ field: 'alias', message: 'bad' }], 'problem');

    expect(toDisplayError(error)).toEqual({ message: INVALID_ALIAS_API_MESSAGE, detail: 'Validation failed' });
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
