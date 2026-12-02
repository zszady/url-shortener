import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { formatDate } from '../utils/formatDate';
import { ShortUrlResult } from './ShortUrlResult';

const created = {
  code: 'aB3xY9z',
  shortUrl: 'http://localhost:8080/aB3xY9z',
  originalUrl: 'https://example.com/very/long/path',
  createdAt: '2026-12-01T10:00:00Z',
  expiresAt: null,
};

function renderResult(overrides: Partial<Parameters<typeof ShortUrlResult>[0]> = {}) {
  const onRefresh = vi.fn();
  render(<ShortUrlResult result={created} refreshing={false} refreshError={null} onRefresh={onRefresh} {...overrides} />);
  return { onRefresh };
}

afterEach(() => {
  vi.useRealTimers();
});

const linkName = (url: string) => `${url} (otwiera się w nowej karcie)`;

describe('ShortUrlResult', () => {
  it('shows the short link opening in a new tab and the stats', () => {
    renderResult();

    const link = screen.getByRole('link', { name: linkName(created.shortUrl) });
    expect(link).toHaveAttribute('href', created.shortUrl);
    expect(link).toHaveAttribute('target', '_blank');
    expect(link).toHaveAttribute('rel', 'noopener noreferrer');
    expect(screen.getByText(created.originalUrl)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: created.originalUrl })).not.toBeInTheDocument();
    expect(screen.getByText(formatDate(created.createdAt))).toBeInTheDocument();
    expect(screen.getByText('Nigdy')).toBeInTheDocument();
    expect(screen.getByText('0')).toBeInTheDocument();
  });

  it('shows click count and expiry date from details', () => {
    renderResult({ result: { ...created, clickCount: 7, expiresAt: '2027-01-01T00:00:00Z' } });

    expect(screen.getByText('7')).toBeInTheDocument();
    expect(screen.getByText(formatDate('2027-01-01T00:00:00Z'))).toHaveTextContent('2027');
  });

  it('copies the short link and hides the confirmation after 2 seconds', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const writeText = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue();
    renderResult();

    await user.click(screen.getByRole('button', { name: 'Kopiuj' }));

    expect(writeText).toHaveBeenCalledWith(created.shortUrl);
    expect(await screen.findByText('Skopiowano!')).toBeInTheDocument();

    vi.advanceTimersByTime(2000);

    await waitFor(() => expect(screen.queryByText('Skopiowano!')).not.toBeInTheDocument());
  });

  it('shows a fallback message when copying is denied', async () => {
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('denied'));
    renderResult();

    await user.click(screen.getByRole('button', { name: 'Kopiuj' }));

    expect(await screen.findByText(/Nie udało się skopiować/)).toBeInTheDocument();
  });

  it('shows a fallback message when the Clipboard API is missing', async () => {
    const user = userEvent.setup();
    vi.stubGlobal('navigator', { ...navigator, clipboard: undefined });
    renderResult();

    await user.click(screen.getByRole('button', { name: 'Kopiuj' }));

    expect(await screen.findByText(/Nie udało się skopiować/)).toBeInTheDocument();
  });

  it('calls onRefresh when the refresh button is clicked', async () => {
    const user = userEvent.setup();
    const { onRefresh } = renderResult();

    await user.click(screen.getByRole('button', { name: 'Odśwież statystyki' }));

    expect(onRefresh).toHaveBeenCalledTimes(1);
  });

  it('disables the refresh button while refreshing', () => {
    renderResult({ refreshing: true });

    expect(screen.getByRole('button', { name: 'Odświeżanie…' })).toBeDisabled();
  });

  it('disables the refresh button when refreshDisabled is set', () => {
    renderResult({ refreshDisabled: true });

    expect(screen.getByRole('button', { name: 'Odśwież statystyki' })).toBeDisabled();
  });

  it('moves focus to the result heading when shown', () => {
    renderResult();

    expect(screen.getByRole('heading', { name: 'Twój krótki link' })).toHaveFocus();
  });

  it('shows a refresh error as an alert', () => {
    renderResult({ refreshError: { message: 'Serwer jest niedostępny, spróbuj ponownie' } });

    expect(screen.getByRole('alert')).toHaveTextContent('Serwer jest niedostępny');
  });
});
