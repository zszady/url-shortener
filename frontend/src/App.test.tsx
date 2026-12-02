import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { INVALID_URL_MESSAGE } from './utils/validateUrl';

const created = {
  code: 'aB3xY9z',
  shortUrl: 'http://localhost:8080/aB3xY9z',
  originalUrl: 'https://example.com/',
  createdAt: '2026-12-01T10:00:00Z',
};

function jsonResponse(body: unknown, status: number, contentType = 'application/json') {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': contentType } });
}

describe('App', () => {
  it('renders the main heading', () => {
    render(<App />);

    expect(screen.getByRole('heading', { level: 1, name: 'URL Shortener' })).toBeInTheDocument();
  });

  it('sends the URL to the API and shows the short link', async () => {
    const user = userEvent.setup();
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(created, 201));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');

    expect(await screen.findByRole('link', { name: created.shortUrl })).toHaveAttribute('href', created.shortUrl);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ url: 'https://example.com/' }) }),
    );
  });

  it('disables the button while the request is pending', async () => {
    const user = userEvent.setup();
    let resolve!: (r: Response) => void;
    vi.spyOn(globalThis, 'fetch').mockReturnValue(new Promise((r) => { resolve = r; }));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');

    expect(screen.getByRole('button', { name: 'Skracanie…' })).toBeDisabled();

    resolve(jsonResponse(created, 201));

    expect(await screen.findByRole('button', { name: 'Skróć' })).toBeEnabled();
  });

  it('does not call the API when client validation fails', async () => {
    const user = userEvent.setup();
    const fetchMock = vi.spyOn(globalThis, 'fetch');
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'ftp://example.com{Enter}');

    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.getByLabelText('Adres URL')).toHaveAccessibleDescription(INVALID_URL_MESSAGE);
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('shows a Polish message with the server detail for a 400 ProblemDetail', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      jsonResponse(
        { title: 'Bad Request', status: 400, detail: 'The provided URL is invalid' },
        400,
        'application/problem+json',
      ),
    );
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Podany adres jest nieprawidłowy.');
    expect(alert).toHaveTextContent('The provided URL is invalid');
  });

  it('shows the unavailable message on a network error and clears it on the next submit', async () => {
    const user = userEvent.setup();
    const fetchMock = vi
      .spyOn(globalThis, 'fetch')
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(jsonResponse(created, 201));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');
    expect(await screen.findByRole('alert')).toHaveTextContent('Serwer jest niedostępny, spróbuj ponownie');

    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    expect(await screen.findByRole('link', { name: created.shortUrl })).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });
});
