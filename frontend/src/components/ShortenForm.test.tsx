import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { INVALID_ALIAS_MESSAGE, RESERVED_ALIAS_MESSAGE } from '../utils/validateAlias';
import { EMPTY_URL_MESSAGE, INVALID_URL_MESSAGE } from '../utils/validateUrl';
import { ShortenForm } from './ShortenForm';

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

  describe('custom alias', () => {
    const aliasLabel = 'Własny alias (opcjonalnie)';
    const hint = /Od 3 do 30 znaków/;

    it('renders an optional alias field described by a hint', () => {
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);

      const alias = screen.getByRole('textbox', { name: aliasLabel });
      expect(alias).toHaveAccessibleDescription(hint);
      expect(alias).toHaveAttribute('aria-invalid', 'false');
    });

    it('keeps a logical focus order: URL, alias, submit button', async () => {
      const user = userEvent.setup();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);

      await user.tab();
      expect(screen.getByLabelText('Adres URL')).toHaveFocus();
      await user.tab();
      expect(screen.getByLabelText(aliasLabel)).toHaveFocus();
      await user.tab();
      expect(screen.getByRole('button', { name: 'Skróć' })).toHaveFocus();
    });

    it('submits the trimmed alias together with the URL', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.type(screen.getByLabelText(aliasLabel), '  moj_link-1  {Enter}');

      expect(onSubmit).toHaveBeenCalledWith({ url: 'https://example.com/', alias: 'moj_link-1' });
    });

    it('omits a whitespace-only alias', async () => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.type(screen.getByLabelText(aliasLabel), '   {Enter}');

      expect(onSubmit).toHaveBeenCalledWith({ url: 'https://example.com/' });
    });

    it.each([
      ['ab', INVALID_ALIAS_MESSAGE],
      ['zły alias', INVALID_ALIAS_MESSAGE],
      ['Admin', RESERVED_ALIAS_MESSAGE],
    ])('blocks submission and focuses the alias for %j', async (value, message) => {
      const user = userEvent.setup();
      const onSubmit = vi.fn();
      render(<ShortenForm loading={false} onSubmit={onSubmit} />);
      const alias = screen.getByLabelText(aliasLabel);

      await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
      await user.type(alias, `${value}{Enter}`);

      expect(onSubmit).not.toHaveBeenCalled();
      expect(alias).toHaveAttribute('aria-invalid', 'true');
      expect(alias).toHaveAccessibleDescription(expect.stringContaining(message));
      expect(alias).toHaveFocus();
    });

    it('clears the alias error on typing', async () => {
      const user = userEvent.setup();
      render(<ShortenForm loading={false} onSubmit={vi.fn()} />);
      const alias = screen.getByLabelText(aliasLabel);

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

      await user.type(screen.getByLabelText(aliasLabel), 'ab{Enter}');

      expect(onSubmit).not.toHaveBeenCalled();
      expect(screen.getByLabelText('Adres URL')).toHaveFocus();
      expect(screen.getByText(EMPTY_URL_MESSAGE)).toBeInTheDocument();
      expect(screen.getByText(INVALID_ALIAS_MESSAGE)).toBeInTheDocument();
    });
  });
});
