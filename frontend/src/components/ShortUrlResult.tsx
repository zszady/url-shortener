import { useEffect, useRef } from 'react';
import type { ShortUrlDetails, ShortUrlResponse } from '../api/shortUrlApi';
import { useCopyToClipboard } from '../hooks/useCopyToClipboard';
import type { DisplayError } from '../utils/apiErrorMessage';
import { formatDate } from '../utils/formatDate';
import { ErrorMessage } from './ErrorMessage';

type ShortUrlResultProps = {
  result: ShortUrlResponse | ShortUrlDetails;
  refreshing: boolean;
  /** Blocks refreshing while something else (e.g. a new submit) is in progress. */
  refreshDisabled?: boolean;
  refreshError: DisplayError | null;
  onRefresh: () => void;
};

const COPY_MESSAGES = {
  idle: '',
  copied: 'Skopiowano!',
  failed: 'Nie udało się skopiować, zaznacz link ręcznie.',
} as const;

export function ShortUrlResult({ result, refreshing, refreshDisabled = false, refreshError, onRefresh }: ShortUrlResultProps) {
  const { status, copy } = useCopyToClipboard();
  const headingRef = useRef<HTMLHeadingElement>(null);

  // Parent remounts this component per code (key), so this moves focus to each new result.
  useEffect(() => {
    headingRef.current?.focus();
  }, []);
  // A freshly created link (POST response) has no stats yet, so it has 0 clicks.
  const clickCount = 'clickCount' in result ? result.clickCount : 0;
  const expiresAt = 'expiresAt' in result ? result.expiresAt : null;

  return (
    <section className="result" aria-labelledby="result-heading">
      <h2 id="result-heading" ref={headingRef} tabIndex={-1}>Twój krótki link</h2>
      <div className="result__link-row">
        <a className="result__link" href={result.shortUrl} target="_blank" rel="noopener noreferrer">
          {result.shortUrl}{' '}
          <span className="visually-hidden">(otwiera się w nowej karcie)</span>
        </a>
        <button type="button" className="button" onClick={() => void copy(result.shortUrl)}>
          Kopiuj
        </button>
      </div>
      {/* Live region stays in the DOM so screen readers announce text changes. */}
      <p className={`result__copy-status result__copy-status--${status}`} aria-live="polite">
        {COPY_MESSAGES[status]}
      </p>

      <h3>Statystyki</h3>
      <dl className="result__stats">
        <dt>Oryginalny adres</dt>
        <dd>{result.originalUrl}</dd>
        <dt>Utworzono</dt>
        <dd>
          <time dateTime={result.createdAt}>{formatDate(result.createdAt)}</time>
        </dd>
        <dt>Wygasa</dt>
        <dd>{expiresAt ? <time dateTime={expiresAt}>{formatDate(expiresAt)}</time> : 'Nigdy'}</dd>
        <dt>Liczba kliknięć</dt>
        <dd>{clickCount}</dd>
      </dl>
      <button type="button" className="button" onClick={onRefresh} disabled={refreshing || refreshDisabled}>
        {refreshing ? 'Odświeżanie…' : 'Odśwież statystyki'}
      </button>
      {refreshError && <ErrorMessage message={refreshError.message} detail={refreshError.detail} />}
    </section>
  );
}
