import { useRef, useState, type ChangeEvent, type FormEvent } from 'react';
import type { CreateShortUrlRequest } from '../api/shortUrlApi';
import { validateAlias } from '../utils/validateAlias';
import { validateUrl } from '../utils/validateUrl';

type ShortenFormProps = {
  loading: boolean;
  onSubmit: (request: CreateShortUrlRequest) => void;
};

const INPUT_ID = 'url-input';
const ERROR_ID = 'url-input-error';
const ALIAS_INPUT_ID = 'alias-input';
const ALIAS_HINT_ID = 'alias-input-hint';
const ALIAS_ERROR_ID = 'alias-input-error';

export function ShortenForm({ loading, onSubmit }: ShortenFormProps) {
  const [value, setValue] = useState('');
  const [validationError, setValidationError] = useState<string | null>(null);
  const [alias, setAlias] = useState('');
  const [aliasError, setAliasError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const aliasRef = useRef<HTMLInputElement>(null);

  function handleChange(event: ChangeEvent<HTMLInputElement>) {
    setValue(event.target.value);
    setValidationError(null);
  }

  function handleAliasChange(event: ChangeEvent<HTMLInputElement>) {
    setAlias(event.target.value);
    setAliasError(null);
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (loading) {
      return;
    }
    const urlResult = validateUrl(value);
    const aliasResult = validateAlias(alias);
    setValidationError(urlResult.ok ? null : urlResult.message);
    setAliasError(aliasResult.ok ? null : aliasResult.message);
    // Focusing the first invalid field makes screen readers announce its error via aria-describedby.
    if (!urlResult.ok) {
      inputRef.current?.focus();
      return;
    }
    if (!aliasResult.ok) {
      aliasRef.current?.focus();
      return;
    }
    onSubmit(aliasResult.alias ? { url: urlResult.url, alias: aliasResult.alias } : { url: urlResult.url });
  }

  const invalid = validationError !== null;
  const aliasInvalid = aliasError !== null;

  return (
    <form className="shorten-form" onSubmit={handleSubmit} noValidate>
      <label htmlFor={INPUT_ID}>Adres URL</label>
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
      {invalid && (
        <p id={ERROR_ID} className="field-error">
          {validationError}
        </p>
      )}

      <label htmlFor={ALIAS_INPUT_ID} className="shorten-form__alias-label">
        Własny alias (opcjonalnie)
      </label>
      <input
        id={ALIAS_INPUT_ID}
        ref={aliasRef}
        type="text"
        autoComplete="off"
        autoCapitalize="off"
        spellCheck={false}
        placeholder="moj-link"
        value={alias}
        onChange={handleAliasChange}
        aria-invalid={aliasInvalid}
        aria-describedby={aliasInvalid ? `${ALIAS_HINT_ID} ${ALIAS_ERROR_ID}` : ALIAS_HINT_ID}
      />
      <p id={ALIAS_HINT_ID} className="field-hint">
        Od 3 do 30 znaków: litery (bez polskich znaków), cyfry, „-” i „_”. Zostaw puste, aby kod
        wygenerował się automatycznie.
      </p>
      {aliasInvalid && (
        <p id={ALIAS_ERROR_ID} className="field-error">
          {aliasError}
        </p>
      )}

      <button type="submit" disabled={loading} aria-busy={loading}>
        {loading ? 'Skracanie…' : 'Skróć'}
      </button>
    </form>
  );
}
