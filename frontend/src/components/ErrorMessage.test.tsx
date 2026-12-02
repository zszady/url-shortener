import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { ErrorMessage } from './ErrorMessage';

describe('ErrorMessage', () => {
  it('renders the message as an alert', () => {
    render(<ErrorMessage message="Coś poszło nie tak." />);

    expect(screen.getByRole('alert')).toHaveTextContent('Coś poszło nie tak.');
    expect(screen.queryByText(/Szczegóły/)).not.toBeInTheDocument();
  });

  it('renders the detail as a supplement', () => {
    render(<ErrorMessage message="Podany adres jest nieprawidłowy." detail="The provided URL is invalid" />);

    expect(screen.getByRole('alert')).toHaveTextContent('Szczegóły: The provided URL is invalid');
  });
});
