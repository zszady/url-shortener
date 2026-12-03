import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';
import {
  ALIAS_TAKEN_MESSAGE,
  INVALID_ALIAS_API_MESSAGE,
  INVALID_EXPIRES_AT_API_MESSAGE,
} from './utils/apiErrorMessage';
import { RECENT_LINKS_KEY } from './hooks/useRecentLinks';
import { formatDate } from './utils/formatDate';
import { INVALID_URL_MESSAGE } from './utils/validateUrl';

const created = {
  code: 'aB3xY9z',
  shortUrl: 'http://localhost:8080/aB3xY9z',
  originalUrl: 'https://example.com/',
  createdAt: '2026-12-01T10:00:00Z',
  expiresAt: null,
};

function jsonResponse(body: unknown, status: number, contentType = 'application/json') {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': contentType } });
}

const linkName = (url: string) => `${url} (otwiera się w nowej karcie)`;

// The short link also shows up in "Ostatnie linki", so result queries are scoped to the result card.
const resultRegion = () => screen.queryByRole('region', { name: 'Twój krótki link' });
const queryResultLink = (url: string) => {
  const region = resultRegion();
  return region ? within(region).queryByRole('link', { name: linkName(url) }) : null;
};
const getResultLink = (url: string) => {
  const link = queryResultLink(url);
  if (!link) {
    throw new Error(`Result link ${url} not found`);
  }
  return link;
};
const findResultLink = (url: string) => waitFor(() => getResultLink(url));

function freezeDate() {
  // Only Date is faked, so user-event and findBy timers keep working.
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date(2026, 11, 2, 12, 0));
}

afterEach(() => {
  vi.useRealTimers();
});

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

    expect(await findResultLink(created.shortUrl)).toHaveAttribute('href', created.shortUrl);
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

  it('shows a rate limit message with the wait time after a 429', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({ title: 'Too Many Requests', status: 429, detail: 'Too many requests, please try again later' }),
        { status: 429, headers: { 'Content-Type': 'application/problem+json', 'Retry-After': '59' } },
      ),
    );
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Za dużo prób. Spróbuj ponownie za 59 s.');
    expect(alert).toHaveTextContent('Too many requests, please try again later');
  });

  it('sends the custom alias and shows the link with it', async () => {
    const user = userEvent.setup();
    const withAlias = { ...created, code: 'moj-link', shortUrl: 'http://localhost:8080/moj-link' };
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(withAlias, 201));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
    await user.click(screen.getByRole('button', { name: /Więcej opcji/ }));
    await user.type(screen.getByLabelText('Własny alias (opcjonalnie)'), 'moj-link{Enter}');

    expect(await findResultLink(withAlias.shortUrl)).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({ body: JSON.stringify({ url: 'https://example.com/', alias: 'moj-link' }) }),
    );
  });

  it('sends the expiration date as ISO-8601 UTC and shows it in the result', async () => {
    freezeDate();
    const user = userEvent.setup();
    const local = '2027-01-01T10:00';
    const expiresAt = new Date(local).toISOString();
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse({ ...created, expiresAt }, 201));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
    await user.click(screen.getByRole('button', { name: /Więcej opcji/ }));
    await user.type(screen.getByLabelText('Wygasa (opcjonalnie)'), local);
    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    await findResultLink(created.shortUrl);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/urls',
      expect.objectContaining({ body: JSON.stringify({ url: 'https://example.com/', expiresAt }) }),
    );
    expect(screen.getByText(formatDate(expiresAt))).toBeInTheDocument();
    expect(screen.queryByText('Nigdy')).not.toBeInTheDocument();
  });

  it('shows a 400 expiresAt error from the API next to the date field, expanding the collapsed options', async () => {
    freezeDate();
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      jsonResponse(
        {
          title: 'Bad Request',
          status: 400,
          detail: 'The provided expiration date is invalid',
          errors: [{ field: 'expiresAt', message: 'Expiration date must be in the future' }],
        },
        400,
        'application/problem+json',
      ),
    );
    render(<App />);
    const dateInput = screen.getByLabelText('Wygasa (opcjonalnie)');
    const toggle = screen.getByRole('button', { name: /Więcej opcji/ });

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
    await user.click(toggle);
    await user.type(dateInput, '2027-01-01T10:00');
    await user.click(toggle);
    expect(dateInput).not.toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    await waitFor(() => expect(dateInput).toHaveAttribute('aria-invalid', 'true'));
    expect(dateInput).toBeVisible();
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    expect(dateInput).toHaveAccessibleDescription(expect.stringContaining(INVALID_EXPIRES_AT_API_MESSAGE));
    expect(dateInput).toHaveFocus();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('shows a taken alias (409) next to the collapsed alias field, expands it and refocuses on a repeated error', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async () =>
      jsonResponse({ title: 'Conflict', status: 409, detail: 'Alias is already taken' }, 409, 'application/problem+json'),
    );
    render(<App />);
    const alias = screen.getByLabelText('Własny alias (opcjonalnie)');
    const submit = screen.getByRole('button', { name: 'Skróć' });
    const toggle = screen.getByRole('button', { name: /Więcej opcji/ });

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
    await user.click(toggle);
    await user.type(alias, 'zajety');
    await user.click(toggle);
    expect(alias).not.toBeVisible();
    await user.click(submit);

    await waitFor(() => expect(alias).toHaveAttribute('aria-invalid', 'true'));
    expect(alias).toBeVisible();
    expect(alias).toHaveAccessibleDescription(expect.stringContaining(ALIAS_TAKEN_MESSAGE));
    expect(alias).toHaveFocus();
    expect(alias).toHaveValue('zajety');
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    await user.click(submit);
    await waitFor(() => expect(alias).toHaveFocus());
    expect(alias).toHaveAttribute('aria-invalid', 'true');
  });

  it('shows an invalid alias (400 with alias errors) next to the alias field and clears it on edit', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      jsonResponse(
        {
          title: 'Bad Request',
          status: 400,
          detail: 'This alias is reserved',
          errors: [{ field: 'alias', message: 'This alias is reserved' }],
        },
        400,
        'application/problem+json',
      ),
    );
    render(<App />);
    const alias = screen.getByLabelText('Własny alias (opcjonalnie)');

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
    await user.click(screen.getByRole('button', { name: /Więcej opcji/ }));
    await user.type(alias, 'zastrzezony{Enter}');

    await waitFor(() => expect(alias).toHaveAttribute('aria-invalid', 'true'));
    expect(alias).toHaveAccessibleDescription(expect.stringContaining(INVALID_ALIAS_API_MESSAGE));
    expect(alias).toHaveFocus();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    await user.type(alias, 'x');
    expect(alias).toHaveAttribute('aria-invalid', 'false');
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

    expect(await findResultLink(created.shortUrl)).toBeInTheDocument();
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
    expect(getResultLink(created.shortUrl)).toBeInTheDocument();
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
    expect(await findResultLink(second.shortUrl)).toBeInTheDocument();

    resolveRefresh(jsonResponse({ ...created, clickCount: 5, expiresAt: null }, 200));

    expect(await screen.findByRole('button', { name: 'Odśwież statystyki' })).toBeEnabled();
    expect(getResultLink(second.shortUrl)).toBeInTheDocument();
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
    await findResultLink(created.shortUrl);
    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    const refresh = screen.getByRole('button', { name: 'Odśwież statystyki' });
    expect(refresh).toBeDisabled();
    await user.click(refresh);
    resolvePost(jsonResponse(second, 201));

    expect(await findResultLink(second.shortUrl)).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('removes the previous result when a new submit fails', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse(created, 201))
      .mockRejectedValueOnce(new TypeError('Failed to fetch'));
    render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');
    await findResultLink(created.shortUrl);
    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(queryResultLink(created.shortUrl)).not.toBeInTheDocument();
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

    expect(await findResultLink(second.shortUrl)).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Odśwież statystyki' })).toBeEnabled();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});

describe('App recent links', () => {
  const recentLink = (url: string) =>
    within(screen.getByRole('region', { name: 'Ostatnie linki' })).queryByRole('link', { name: linkName(url) });

  it('adds a created link to the list and keeps it after remount', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(jsonResponse(created, 201));
    const { unmount } = render(<App />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');
    await findResultLink(created.shortUrl);
    expect(recentLink(created.shortUrl)).toBeInTheDocument();

    unmount();
    render(<App />);

    expect(recentLink(created.shortUrl)).toBeInTheDocument();
    expect(queryResultLink(created.shortUrl)).not.toBeInTheDocument();
  });

  it('renders the app when stored data is corrupted', () => {
    localStorage.setItem(RECENT_LINKS_KEY, '{broken json');

    render(<App />);

    expect(screen.getByRole('heading', { level: 1, name: 'URL Shortener' })).toBeInTheDocument();
    expect(screen.getByText('Nie masz jeszcze żadnych linków w tej przeglądarce.')).toBeInTheDocument();
  });
});
