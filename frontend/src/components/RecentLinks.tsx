import { useState } from 'react';
import { useCopyToClipboard } from '../hooks/useCopyToClipboard';
import type { RecentLink } from '../hooks/useRecentLinks';
import { formatDate } from '../utils/formatDate';

type RecentLinksProps = {
  links: RecentLink[];
  onClear: () => void;
};

export const CLEAR_CONFIRM_MESSAGE = 'Usunąć listę ostatnich linków z tej przeglądarki?';

function isExpired(expiresAt: string | null, now: number): boolean {
  if (expiresAt === null) {
    return false;
  }
  const time = Date.parse(expiresAt);
  return !Number.isNaN(time) && time <= now;
}

export function RecentLinks({ links, onClear }: RecentLinksProps) {
  const { status, copy } = useCopyToClipboard();
  const [copiedUrl, setCopiedUrl] = useState('');
  // Captured once per mount: render must stay pure, and minute-level precision is enough for a badge.
  const [now] = useState(() => Date.now());

  function handleCopy(shortUrl: string) {
    setCopiedUrl(shortUrl);
    void copy(shortUrl);
  }

  function handleClear() {
    // Native confirm: accessible and keyboard friendly out of the box, no extra dialog component.
    if (window.confirm(CLEAR_CONFIRM_MESSAGE)) {
      onClear();
    }
  }

  const statusMessage =
    status === 'copied'
      ? `Skopiowano: ${copiedUrl}`
      : status === 'failed'
        ? 'Nie udało się skopiować, zaznacz link ręcznie.'
        : '';

  return (
    <section className="recent" aria-labelledby="recent-heading">
      <div className="recent__header">
        <h2 id="recent-heading">Ostatnie linki</h2>
        {links.length > 0 && (
          <button type="button" className="button" onClick={handleClear}>
            Wyczyść
          </button>
        )}
      </div>
      {links.length === 0 ? (
        <p className="recent__empty">Nie masz jeszcze żadnych linków w tej przeglądarce.</p>
      ) : (
        <ul className="recent__list">
          {links.map((link) => (
            <li key={link.code} className="recent__item">
              <div className="recent__main">
                <a className="recent__link" href={link.shortUrl} target="_blank" rel="noopener noreferrer">
                  {link.shortUrl}{' '}
                  <span className="visually-hidden">(otwiera się w nowej karcie)</span>
                </a>
                <p className="recent__original">{link.originalUrl}</p>
                <p className="recent__meta">
                  Utworzono <time dateTime={link.createdAt}>{formatDate(link.createdAt)}</time>
                  {isExpired(link.expiresAt, now) && <span className="recent__expired"> · wygasł</span>}
                </p>
              </div>
              <button
                type="button"
                className="button"
                aria-label={`Kopiuj ${link.code}`}
                onClick={() => handleCopy(link.shortUrl)}
              >
                Kopiuj
              </button>
            </li>
          ))}
        </ul>
      )}
      {/* One live region for the whole list, always in the DOM, so each copy is announced once. */}
      <p className={`recent__copy-status recent__copy-status--${status}`} aria-live="polite">
        {statusMessage}
      </p>
    </section>
  );
}
