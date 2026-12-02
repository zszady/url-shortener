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

const linkName = (url: string) => `${url} (otwiera się w nowej karcie)`;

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

    expect(await screen.findByRole('link', { name: linkName(created.shortUrl) })).toHaveAttribute('href', created.shortUrl);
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

  it('sends the custom alias and shows the link with it', async () => {
    const user = userEvent.setup();
    const withAlias = { ...created, code: 'moj-link', shortUrl: 'http://localhost:8080/moj-link' };
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(withAlias, 201));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
    await user.type(screen.getByLabelText('Własny alias (opcjonalnie)'), 'moj-link{Enter}');

    expect(await screen.findByRole('link', { name: linkName(withAlias.shortUrl) })).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({ body: JSON.stringify({ url: 'https://example.com/', alias: 'moj-link' }) }),
    );
  });

  it('shows a Polish message when the alias is already taken (409)', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      jsonResponse(
        { title: 'Conflict', status: 409, detail: 'Alias is already taken' },
        409,
        'application/problem+json',
      ),
    );
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
    await user.type(screen.getByLabelText('Własny alias (opcjonalnie)'), 'zajety{Enter}');

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Ten alias jest już zajęty, wybierz inny.');
    expect(alert).toHaveTextContent('Alias is already taken');
    expect(screen.getByLabelText('Własny alias (opcjonalnie)')).toHaveValue('zajety');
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

    expect(await screen.findByRole('link', { name: linkName(created.shortUrl) })).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('refreshes stats with getShortUrl', async () => {
    const user = userEvent.setup();
    const fetchMock = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(created, 201))
      .mockResolvedValueOnce(jsonResponse({ ...created, clickCount: 3, expiresAt: null }, 200));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');
    await user.click(await screen.findByRole('button', { name: 'Odśwież statystyki' }));

    expect(await screen.findByText('3')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenLastCalledWith(`/api/urls/${created.code}`, expect.anything());
  });

  it('shows a refresh error without hiding the result', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(created, 201))
      .mockRejectedValueOnce(new TypeError('Failed to fetch'));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');
    await user.click(await screen.findByRole('button', { name: 'Odśwież statystyki' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Serwer jest niedostępny, spróbuj ponownie');
    expect(screen.getByRole('link', { name: linkName(created.shortUrl) })).toBeInTheDocument();
  });

  it('ignores a stale refresh response after a new link was created', async () => {
    const user = userEvent.setup();
    const second = { ...created, code: 'zzz9999', shortUrl: 'http://localhost:8080/zzz9999' };
    let resolveRefresh!: (r: Response) => void;
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(created, 201))
      .mockReturnValueOnce(new Promise((r) => { resolveRefresh = r; }))
      .mockResolvedValueOnce(jsonResponse(second, 201));
    render(<App />);

    const input = screen.getByLabelText('Adres URL');
    await user.type(input, 'https://example.com{Enter}');
    await user.click(await screen.findByRole('button', { name: 'Odśwież statystyki' }));
    await user.click(screen.getByRole('button', { name: 'Skróć' }));
    expect(await screen.findByRole('link', { name: linkName(second.shortUrl) })).toBeInTheDocument();

    resolveRefresh(jsonResponse({ ...created, clickCount: 5, expiresAt: null }, 200));

    expect(await screen.findByRole('button', { name: 'Odśwież statystyki' })).toBeEnabled();
    expect(screen.getByRole('link', { name: linkName(second.shortUrl) })).toBeInTheDocument();
    expect(screen.queryByText('5')).not.toBeInTheDocument();
  });

  it('blocks refreshing while a new submit is pending and shows the new result', async () => {
    const user = userEvent.setup();
    const second = { ...created, code: 'zzz9999', shortUrl: 'http://localhost:8080/zzz9999' };
    let resolvePost!: (r: Response) => void;
    const fetchMock = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(created, 201))
      .mockReturnValueOnce(new Promise((r) => { resolvePost = r; }));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');
    await screen.findByRole('link', { name: linkName(created.shortUrl) });
    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    const refresh = screen.getByRole('button', { name: 'Odśwież statystyki' });
    expect(refresh).toBeDisabled();
    await user.click(refresh);
    resolvePost(jsonResponse(second, 201));

    expect(await screen.findByRole('link', { name: linkName(second.shortUrl) })).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('removes the previous result when a new submit fails', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(created, 201))
      .mockRejectedValueOnce(new TypeError('Failed to fetch'));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');
    await screen.findByRole('link', { name: linkName(created.shortUrl) });
    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: linkName(created.shortUrl) })).not.toBeInTheDocument();
  });

  it('moves focus to the result heading after shortening', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(created, 201));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');

    expect(await screen.findByRole('heading', { name: 'Twój krótki link' })).toHaveFocus();
  });

  it('does not show an error from a stale refresh under the new result', async () => {
    const user = userEvent.setup();
    const second = { ...created, code: 'zzz9999', shortUrl: 'http://localhost:8080/zzz9999' };
    let rejectRefresh!: (e: Error) => void;
    let resolvePost!: (r: Response) => void;
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(created, 201))
      .mockReturnValueOnce(new Promise((_, reject) => { rejectRefresh = reject; }))
      .mockReturnValueOnce(new Promise((r) => { resolvePost = r; }));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');
    await user.click(await screen.findByRole('button', { name: 'Odśwież statystyki' }));
    await user.click(screen.getByRole('button', { name: 'Skróć' }));
    rejectRefresh(new TypeError('Failed to fetch'));
    resolvePost(jsonResponse(second, 201));

    expect(await screen.findByRole('link', { name: linkName(second.shortUrl) })).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Odśwież statystyki' })).toBeEnabled();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});
