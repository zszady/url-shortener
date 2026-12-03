import { useEffect, useRef, useState, type ChangeEvent, type FormEvent } from 'react';
import { flushSync } from 'react-dom';
import type { CreateShortUrlRequest } from '../api/shortUrlApi';
import type { DisplayError, FormField } from '../utils/apiErrorMessage';
import { validateAlias } from '../utils/validateAlias';
import { toDateTimeLocalValue, validateExpiresAt } from '../utils/validateExpiresAt';
import { validateUrl } from '../utils/validateUrl';

type ShortenFormProps = {
  loading: boolean;
  onSubmit: (request: CreateShortUrlRequest) => void;
  /** API error bound to one field (`field` set); shown next to that field instead of a global alert. */
  serverError?: DisplayError | null;
  /** Called when the user edits a field, so the parent can drop that field's stale server error. */
  onFieldChange?: (field: FormField) => void;
};

const INPUT_ID = 'url-input';
const ERROR_ID = 'url-input-error';
const ALIAS_INPUT_ID = 'alias-input';
const ALIAS_HINT_ID = 'alias-input-hint';
const ALIAS_ERROR_ID = 'alias-input-error';
const EXPIRES_INPUT_ID = 'expires-at-input';
const EXPIRES_HINT_ID = 'expires-at-input-hint';
const EXPIRES_ERROR_ID = 'expires-at-input-error';
const OPTIONS_ID = 'shorten-form-options';

function isOptionsField(error: DisplayError | null): boolean {
  return error?.field === 'alias' || error?.field === 'expiresAt';
}

export function ShortenForm({ loading, onSubmit, serverError = null, onFieldChange }: ShortenFormProps) {
  const [value, setValue] = useState('');
  const [validationError, setValidationError] = useState<string | null>(null);
  const [alias, setAlias] = useState('');
  const [aliasError, setAliasError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const aliasRef = useRef<HTMLInputElement>(null);
  const [expiresAt, setExpiresAt] = useState('');
  const [expiresAtError, setExpiresAtError] = useState<string | null>(null);
  // `min` is only a picker hint; it is refreshed on focus so it does not go stale while the page is open.
  const [minExpiresAt, setMinExpiresAt] = useState(() => toDateTimeLocalValue(Date.now()));
  const expiresAtRef = useRef<HTMLInputElement>(null);
  const [optionsOpen, setOptionsOpen] = useState(() => isOptionsField(serverError));
  const [lastServerError, setLastServerError] = useState(serverError);

  // A field error from the API must never sit in a hidden field: open the section during render
  // (React's "adjust state when a prop changes" pattern), so the focus effect below sees a visible input.
  if (serverError !== lastServerError) {
    setLastServerError(serverError);
    if (isOptionsField(serverError)) {
      setOptionsOpen(true);
    }
  }

  // Syncs DOM focus with an error that arrives from the API after submit.
  // Depends on the error object, so the same error returned again (a new object) moves focus again.
  useEffect(() => {
    if (serverError?.field === 'alias') {
      aliasRef.current?.focus();
    } else if (serverError?.field === 'expiresAt') {
      expiresAtRef.current?.focus();
    }
  }, [serverError]);

  function handleChange(event: ChangeEvent<HTMLInputElement>) {
    setValue(event.target.value);
    setValidationError(null);
  }

  function handleAliasChange(event: ChangeEvent<HTMLInputElement>) {
    setAlias(event.target.value);
    setAliasError(null);
    onFieldChange?.('alias');
  }

  function handleExpiresAtChange(event: ChangeEvent<HTMLInputElement>) {
    setExpiresAt(event.target.value);
    setExpiresAtError(null);
    onFieldChange?.('expiresAt');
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
    const expiresAtResult = validateExpiresAt(expiresAt);
    setExpiresAtError(expiresAtResult.ok ? null : expiresAtResult.message);
    // An invalid option must never stay in a hidden section, whichever field gets focus.
    const optionsInvalid = !aliasResult.ok || !expiresAtResult.ok;
    // Focusing the first invalid field makes screen readers announce its error via aria-describedby.
    if (!urlResult.ok) {
      if (optionsInvalid) {
        setOptionsOpen(true);
      }
      inputRef.current?.focus();
      return;
    }
    if (optionsInvalid) {
      // A hidden input cannot take focus, so the section must be committed as open before focusing.
      flushSync(() => setOptionsOpen(true));
    }
    if (!aliasResult.ok) {
      aliasRef.current?.focus();
      return;
    }
    if (!expiresAtResult.ok) {
      expiresAtRef.current?.focus();
      return;
    }
    const request: CreateShortUrlRequest = { url: urlResult.url };
    if (aliasResult.alias) {
      request.alias = aliasResult.alias;
    }
    if (expiresAtResult.expiresAt) {
      request.expiresAt = expiresAtResult.expiresAt;
    }
    onSubmit(request);
  }

  const invalid = validationError !== null;
  const serverMessage = (field: FormField) => (serverError?.field === field ? serverError.message : null);
  const shownAliasError = aliasError ?? serverMessage('alias');
  const aliasInvalid = shownAliasError !== null;
  const shownExpiresAtError = expiresAtError ?? serverMessage('expiresAt');
  const expiresAtInvalid = shownExpiresAtError !== null;
  const filledOptions = [alias.trim() !== '' && 'alias', expiresAt !== '' && 'wygasa']
    .filter(Boolean)
    .join(', ');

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

      <button
        type="button"
        className="options-toggle"
        aria-expanded={optionsOpen}
        aria-controls={OPTIONS_ID}
        onClick={() => setOptionsOpen((open) => !open)}
      >
        {filledOptions ? `Więcej opcji (${filledOptions})` : 'Więcej opcji'}
      </button>

      <div id={OPTIONS_ID} className="shorten-form__options" hidden={!optionsOpen}>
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
            {shownAliasError}
          </p>
        )}

        <label htmlFor={EXPIRES_INPUT_ID} className="shorten-form__expires-label">
          Wygasa (opcjonalnie)
        </label>
        <input
          id={EXPIRES_INPUT_ID}
          ref={expiresAtRef}
          type="datetime-local"
          min={minExpiresAt}
          value={expiresAt}
          onChange={handleExpiresAtChange}
          onFocus={() => setMinExpiresAt(toDateTimeLocalValue(Date.now()))}
          aria-invalid={expiresAtInvalid}
          aria-describedby={expiresAtInvalid ? `${EXPIRES_HINT_ID} ${EXPIRES_ERROR_ID}` : EXPIRES_HINT_ID}
        />
        <p id={EXPIRES_HINT_ID} className="field-hint">
          Data i godzina w Twojej strefie czasowej. Zostaw puste, aby link nigdy nie wygasł.
        </p>
        {expiresAtInvalid && (
          <p id={EXPIRES_ERROR_ID} className="field-error">
            {shownExpiresAtError}
          </p>
        )}
      </div>

      <button type="submit" disabled={loading} aria-busy={loading}>
        {loading ? 'Skracanie…' : 'Skróć'}
      </button>
    </form>
  );
}
