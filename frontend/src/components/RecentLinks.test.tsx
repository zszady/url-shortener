import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { RecentLink } from '../hooks/useRecentLinks';
import { CLEAR_CONFIRM_MESSAGE, RecentLinks } from './RecentLinks';

const a: RecentLink = {
  code: 'aaa',
  shortUrl: 'http://localhost:8080/aaa',
  originalUrl: 'https://example.com/a',
  createdAt: '2026-12-01T10:00:00Z',
  expiresAt: null,
};
const b: RecentLink = { ...a, code: 'bbb', shortUrl: 'http://localhost:8080/bbb', originalUrl: 'https://example.com/b' };

afterEach(() => {
  vi.useRealTimers();
});

describe('RecentLinks', () => {
  it('shows an empty state without the clear button', () => {
    render(<RecentLinks links={[]} onClear={vi.fn()} />);

    expect(screen.getByText('Nie masz jeszcze żadnych linków w tej przeglądarce.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Wyczyść' })).not.toBeInTheDocument();
  });

  it('lists short links opening in a new tab and original URLs as text', () => {
    render(<RecentLinks links={[a, b]} onClear={vi.fn()} />);

    expect(screen.getAllByRole('listitem')).toHaveLength(2);
    const link = screen.getByRole('link', { name: `${a.shortUrl} (otwiera się w nowej karcie)` });
    expect(link).toHaveAttribute('href', a.shortUrl);
    expect(link).toHaveAttribute('target', '_blank');
    expect(link).toHaveAttribute('rel', 'noopener noreferrer');
    expect(screen.getByText(a.originalUrl)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: a.originalUrl })).not.toBeInTheDocument();
  });

  it('copies the chosen link and announces it in a shared live region', async () => {
    const user = userEvent.setup();
    const writeText = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue();
    render(<RecentLinks links={[a, b]} onClear={vi.fn()} />);

    await user.click(screen.getByRole('button', { name: `Kopiuj ${b.code}` }));

    expect(writeText).toHaveBeenCalledWith(b.shortUrl);
    expect(await screen.findByText(`Skopiowano: ${b.shortUrl}`)).toHaveAttribute('aria-live', 'polite');
  });

  it('shows a fallback message when copying fails', async () => {
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('denied'));
    render(<RecentLinks links={[a]} onClear={vi.fn()} />);

    await user.click(screen.getByRole('button', { name: `Kopiuj ${a.code}` }));

    expect(await screen.findByText('Nie udało się skopiować, zaznacz link ręcznie.')).toBeInTheDocument();
  });

  it('clears the list after confirmation', async () => {
    const user = userEvent.setup();
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true);
    const onClear = vi.fn();
    render(<RecentLinks links={[a]} onClear={onClear} />);

    await user.click(screen.getByRole('button', { name: 'Wyczyść' }));

    expect(confirm).toHaveBeenCalledWith(CLEAR_CONFIRM_MESSAGE);
    expect(onClear).toHaveBeenCalledTimes(1);
  });

  it('keeps the list when confirmation is cancelled', async () => {
    const user = userEvent.setup();
    vi.spyOn(window, 'confirm').mockReturnValue(false);
    const onClear = vi.fn();
    render(<RecentLinks links={[a]} onClear={onClear} />);

    await user.click(screen.getByRole('button', { name: 'Wyczyść' }));

    expect(onClear).not.toHaveBeenCalled();
  });

  it('marks expired links', () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-02T12:00:00Z'));
    render(
      <RecentLinks
        links={[{ ...a, expiresAt: '2026-12-02T11:00:00Z' }, { ...b, expiresAt: '2026-12-03T11:00:00Z' }]}
        onClear={vi.fn()}
      />,
    );

    const [expired, active] = screen.getAllByRole('listitem');
    expect(expired).toHaveTextContent('wygasł');
    expect(active).not.toHaveTextContent('wygasł');
  });
});
