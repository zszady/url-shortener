import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { EMPTY_URL_MESSAGE, INVALID_URL_MESSAGE } from '../utils/validateUrl';
import { ShortenForm } from './ShortenForm';

describe('ShortenForm', () => {
  it('submits the normalized URL when Enter is pressed', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<ShortenForm loading={false} onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Adres URL'), '  https://example.com/a  {Enter}');

    expect(onSubmit).toHaveBeenCalledWith('https://example.com/a');
  });

  it('submits when the button is clicked', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<ShortenForm loading={false} onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Adres URL'), 'http://example.com');
    await user.click(screen.getByRole('button', { name: 'Skróć' }));

    expect(onSubmit).toHaveBeenCalledWith('http://example.com/');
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
});
