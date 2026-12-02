import { describe, expect, it } from 'vitest';
import {
  ApiError,
  SERVER_ERROR_MESSAGE,
  SERVER_UNAVAILABLE_MESSAGE,
  UNEXPECTED_RESPONSE_MESSAGE,
} from '../api/shortUrlApi';
import { CODE_GENERATION_MESSAGE, INVALID_URL_API_MESSAGE, toDisplayError } from './apiErrorMessage';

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

  it('falls back to a generic message for non-API errors', () => {
    expect(toDisplayError(new Error('boom'))).toEqual({ message: UNEXPECTED_RESPONSE_MESSAGE });
  });
});
