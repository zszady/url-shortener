import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { INVALID_ALIAS_MESSAGE, RESERVED_ALIAS_MESSAGE } from '../utils/validateAlias';
import {
  PAST_EXPIRES_AT_MESSAGE,
  TOO_LATE_EXPIRES_AT_MESSAGE,
  toDateTimeLocalValue,
} from '../utils/validateExpiresAt';
import { EMPTY_URL_MESSAGE, INVALID_URL_MESSAGE } from '../utils/validateUrl';
import { ShortenForm } from './ShortenForm';

const optionsToggle = () => screen.getByRole('button', { name: /Więcej opcji/ });

describe('ShortenForm', () => {
  it('submits the normalized URL when Enter is pressed', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<ShortenForm loading={false} onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Adres URL'), '  https://example.com/a  {Enter}');

    expect(onSubmit).toHaveBeenCalledWith({ url: 'https://example.com/a' });
  });

  it('submits when the button is clicked', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<ShortenForm loading={false} onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Adres URL'), 'http://example.com');
    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    expect(onSubmit).toHaveBeenCalledWith({ url: 'http://example.com/' });
  });

  it('shows an accessible error and does not submit an empty value', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<ShortenForm loading={false} onSubmit={onSubmit} />);

    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    const input = screen.getByLabelText('Adres URL');
    expect(onSubmit).not.toHaveBeenCalled();
    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(input).toHaveAccessibleDescription(EMPTY_URL_MESSAGE);
    expect(input).toHaveFocus();
  });

  it('shows an error for a non-http URL and clears it on typing', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<ShortenForm loading={false} onSubmit={onSubmit} />);
    const input = screen.getByLabelText('Adres URL');

    await user.type(input, 'javascript:alert(1){Enter}');

    expect(onSubmit).not.toHaveBeenCalled();
    expect(input).toHaveAccessibleDescription(INVALID_URL_MESSAGE);

    await user.type(input, 'x');

    expect(input).toHaveAttribute('aria-invalid', 'false');
    expect(screen.queryByText(INVALID_URL_MESSAGE)).not.toBeInTheDocument();
  });

  it('disables the button and blocks submission while loading', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<ShortenForm loading onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');

    expect(screen.getByRole('button', { name: 'Skracanie…' })).toBeDisabled();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  describe('collapsible options', () => {
    it('is collapsed by default, keeping the URL field and submit button visible', () => {
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);

      expect(optionsToggle()).toHaveAttribute('aria-expanded', 'false');
      expect(screen.getByLabelText('Adres URL')).toBeVisible();
      expect(screen.getByRole('button', { name: 'Skróć' })).toBeVisible();
      expect(screen.queryByRole('textbox', { name: 'Własny alias (opcjonalnie)' })).not.toBeInTheDocument();
      expect(screen.getByLabelText('Wygasa (opcjonalnie)')).not.toBeVisible();
    });

    it('expands and collapses with the mouse', async () => {
      const user = userEvent.setup();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);

      await user.click(optionsToggle());
      expect(optionsToggle()).toHaveAttribute('aria-expanded', 'true');
      expect(screen.getByRole('textbox', { name: 'Własny alias (opcjonalnie)' })).toBeVisible();

      await user.click(optionsToggle());
      expect(optionsToggle()).toHaveAttribute('aria-expanded', 'false');
      expect(screen.getByLabelText('Własny alias (opcjonalnie)')).not.toBeVisible();
    });

    it.each(['{Enter}', ' '])('toggles with the keyboard (%j)', async (key) => {
      const user = userEvent.setup();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);

      await user.tab();
      await user.tab();
      expect(optionsToggle()).toHaveFocus();
      await user.keyboard(key);
      expect(optionsToggle()).toHaveAttribute('aria-expanded', 'true');
      await user.keyboard(key);
      expect(optionsToggle()).toHaveAttribute('aria-expanded', 'false');
    });

    it('skips the hidden fields in the Tab order when collapsed', async () => {
      const user = userEvent.setup();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);

      await user.tab();
      await user.tab();
      await user.tab();

      expect(screen.getByRole('button', { name: 'Skróć' })).toHaveFocus();
    });

    it('keeps and submits filled values after collapsing, and lists them on the toggle', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.click(optionsToggle());
      await user.type(screen.getByLabelText('Własny alias (opcjonalnie)'), 'moj-link');
      await user.click(optionsToggle());

      expect(optionsToggle()).toHaveAccessibleName('Więcej opcji (alias)');
      await user.click(screen.getByRole('button', { name: 'Skróć' }));

      expect(onSubmit).toHaveBeenCalledWith({ url: 'https://example.com/', alias: 'moj-link' });
    });

    it('expands to reveal an invalid alias even when the URL is invalid too, keeping focus on the URL', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);
      const alias = screen.getByLabelText('Własny alias (opcjonalnie)');

      await user.click(optionsToggle());
      await user.type(alias, 'ab');
      await user.click(optionsToggle());
      expect(alias).not.toBeVisible();
      await user.click(screen.getByRole('button', { name: 'Skróć' }));

      expect(onSubmit).not.toHaveBeenCalled();
      expect(optionsToggle()).toHaveAttribute('aria-expanded', 'true');
      expect(screen.getByText(EMPTY_URL_MESSAGE)).toBeVisible();
      expect(alias).toBeVisible();
      expect(screen.getByText(INVALID_ALIAS_MESSAGE)).toBeVisible();
      expect(screen.getByLabelText('Adres URL')).toHaveFocus();
    });
  });

  describe('custom alias', () => {
    const aliasLabel = 'Własny alias (opcjonalnie)';
    const hint = /Od 3 do 30 znaków/;

    it('renders an optional alias field described by a hint', async () => {
      const user = userEvent.setup();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);
      await user.click(optionsToggle());

      const alias = screen.getByRole('textbox', { name: aliasLabel });
      expect(alias).toHaveAccessibleDescription(hint);
      expect(alias).toHaveAttribute('aria-invalid', 'false');
    });

    it('keeps a logical focus order when expanded: URL, toggle, alias, expiration, submit button', async () => {
      const user = userEvent.setup();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);

      await user.tab();
      expect(screen.getByLabelText('Adres URL')).toHaveFocus();
      await user.tab();
      expect(optionsToggle()).toHaveFocus();
      await user.keyboard('{Enter}');
      await user.tab();
      expect(screen.getByLabelText(aliasLabel)).toHaveFocus();
      await user.tab();
      expect(screen.getByLabelText('Wygasa (opcjonalnie)')).toHaveFocus();
      await user.tab();
      expect(screen.getByRole('button', { name: 'Skróć' })).toHaveFocus();
    });

    it('submits the trimmed alias together with the URL', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);
      await user.click(optionsToggle());

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.type(screen.getByLabelText(aliasLabel), '  moj_link-1  {Enter}');

      expect(onSubmit).toHaveBeenCalledWith({ url: 'https://example.com/', alias: 'moj_link-1' });
    });

    it('omits a whitespace-only alias', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);
      await user.click(optionsToggle());

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.type(screen.getByLabelText(aliasLabel), '   {Enter}');

      expect(onSubmit).toHaveBeenCalledWith({ url: 'https://example.com/' });
    });

    it.each([
      ['ab', INVALID_ALIAS_MESSAGE],
      ['zły alias', INVALID_ALIAS_MESSAGE],
      ['Admin', RESERVED_ALIAS_MESSAGE],
    ])('blocks submission, expands the options and focuses the alias for %j', async (value, message) => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);
      const alias = screen.getByLabelText(aliasLabel);

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.click(optionsToggle());
      await user.type(alias, value);
      await user.click(optionsToggle());
      expect(alias).not.toBeVisible();
      await user.click(screen.getByRole('button', { name: 'Skróć' }));

      expect(alias).toBeVisible();
      expect(optionsToggle()).toHaveAttribute('aria-expanded', 'true');
      expect(onSubmit).not.toHaveBeenCalled();
      expect(alias).toHaveAttribute('aria-invalid', 'true');
      expect(alias).toHaveAccessibleDescription(expect.stringContaining(message));
      expect(alias).toHaveFocus();
    });

    it('clears the alias error on typing', async () => {
      const user = userEvent.setup();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);
      const alias = screen.getByLabelText(aliasLabel);
      await user.click(optionsToggle());

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.type(alias, 'ab{Enter}');
      await user.type(alias, 'c');

      expect(alias).toHaveAttribute('aria-invalid', 'false');
      expect(screen.queryByText(INVALID_ALIAS_MESSAGE)).not.toBeInTheDocument();
    });

    it('shows both errors and focuses the URL field first', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);
      await user.click(optionsToggle());

      await user.type(screen.getByLabelText(aliasLabel), 'ab{Enter}');

      expect(onSubmit).not.toHaveBeenCalled();
      expect(screen.getByLabelText('Adres URL')).toHaveFocus();
      expect(screen.getByText(EMPTY_URL_MESSAGE)).toBeInTheDocument();
      expect(screen.getByText(INVALID_ALIAS_MESSAGE)).toBeInTheDocument();
    });
  });

  describe('expiration date', () => {
    const expiresLabel = 'Wygasa (opcjonalnie)';
    const NOW = new Date(2026, 11, 2, 12, 30).getTime();

    beforeEach(() => {
      // Only Date is faked, so user-event's internal timers keep working.
      vi.useFakeTimers({ toFake: ['Date'] });
      vi.setSystemTime(NOW);
    });

    afterEach(() => {
      vi.useRealTimers();
    });

    it('omits expiresAt when the field is empty', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com{Enter}');

      expect(onSubmit).toHaveBeenCalledWith({ url: 'https://example.com/' });
    });

    it('submits the date converted to ISO-8601 UTC', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.click(optionsToggle());
      await user.type(screen.getByLabelText(expiresLabel), '2027-01-01T10:00');
      await user.click(screen.getByRole('button', { name: 'Skróć' }));

      expect(onSubmit).toHaveBeenCalledWith({
        url: 'https://example.com/',
        expiresAt: new Date('2027-01-01T10:00').toISOString(),
      });
    });

    it.each([
      ['in the past', '2026-12-01T12:00', PAST_EXPIRES_AT_MESSAGE],
      ['too far in the future', '10000-01-02T00:00', TOO_LATE_EXPIRES_AT_MESSAGE],
    ])('rejects a date %s, expanding the collapsed options, with an accessible error and focus', async (_, value, message) => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);
      const input = screen.getByLabelText(expiresLabel);

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      // jsdom drops datetime-local values it cannot parse, so the extreme value is set directly.
      fireEvent.change(input, { target: { value } });
      expect(input).not.toBeVisible();
      await user.click(screen.getByRole('button', { name: 'Skróć' }));

      expect(input).toBeVisible();
      expect(onSubmit).not.toHaveBeenCalled();
      expect(input).toHaveAttribute('aria-invalid', 'true');
      expect(input).toHaveAccessibleDescription(expect.stringContaining(message));
      expect(input).toHaveFocus();
    });

    it('sets min to the current local time', () => {
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);

      expect(screen.getByLabelText(expiresLabel)).toHaveAttribute('min', toDateTimeLocalValue(NOW));
    });

    it('shows and focuses an expiration error coming from the API', () => {
      render(
        <ShortenForm
          loading={false}
          onSubmit={vi.fn()}
          serverError={{ message: 'Błąd z serwera', field: 'expiresAt' }}
        />,
      );

      const input = screen.getByLabelText(expiresLabel);
      expect(input).toBeVisible();
      expect(input).toHaveAttribute('aria-invalid', 'true');
      expect(input).toHaveAccessibleDescription(expect.stringContaining('Błąd z serwera'));
      expect(input).toHaveFocus();
    });
  });

  describe('server field errors', () => {
    it('shows and focuses an alias error coming from the API', () => {
      render(<ShortenForm loading={false} onSubmit={vi.fn()} serverError={{ message: 'Zajęty', field: 'alias' }} />);

      const alias = screen.getByLabelText('Własny alias (opcjonalnie)');
      expect(alias).toBeVisible();
      expect(alias).toHaveAttribute('aria-invalid', 'true');
      expect(alias).toHaveAccessibleDescription(expect.stringContaining('Zajęty'));
      expect(alias).toHaveFocus();
    });

    it('reports which field was edited so the parent can clear its server error', async () => {
      const user = userEvent.setup();
      const onFieldChange = vi.fn();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} onFieldChange={onFieldChange} />);
      await user.click(optionsToggle());

      await user.type(screen.getByLabelText('Własny alias (opcjonalnie)'), 'a');

      expect(onFieldChange).toHaveBeenCalledWith('alias');
    });
  });
});
