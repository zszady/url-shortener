import { useRef, useState, type ChangeEvent, type FormEvent } from 'react';
import { validateUrl } from '../utils/validateUrl';

type ShortenFormProps = {
  loading: boolean;
  onSubmit: (url: string) => void;
};

const INPUT_ID = 'url-input';
const ERROR_ID = 'url-input-error';

export function ShortenForm({ loading, onSubmit }: ShortenFormProps) {
  const [value, setValue] = useState('');
  const [validationError, setValidationError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  function handleChange(event: ChangeEvent<HTMLInputElement>) {
    setValue(event.target.value);
    setValidationError(null);
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (loading) {
      return;
    }
    const result = validateUrl(value);
    if (!result.ok) {
      setValidationError(result.message);
      // Focusing the field makes screen readers announce the error via aria-describedby.
      inputRef.current?.focus();
      return;
    }
    setValidationError(null);
    onSubmit(result.url);
  }

  const invalid = validationError !== null;

  return (
    <form className="shorten-form" onSubmit={handleSubmit} noValidate>
      <label htmlFor={INPUT_ID}>Adres URL</label>
      <div className="shorten-form__row">
        <input
          id={INPUT_ID}
          ref={inputRef}
          type="url"
          inputMode="url"
          autoComplete="url"
          placeholder="https://example.com/bardzo/dlugi/adres"
          value={value}
          onChange={handleChange}
          aria-invalid={invalid}
          aria-describedby={invalid ? ERROR_ID : undefined}
        />
        <button type="submit" disabled={loading} aria-busy={loading}>
          {loading ? 'Skracanie…' : 'Skróć'}
        </button>
      </div>
      {invalid && (
        <p id={ERROR_ID} className="field-error">
          {validationError}
        </p>
      )}
    </form>
  );
}
