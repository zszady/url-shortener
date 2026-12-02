import { useState } from 'react';
import { createShortUrl, type ShortUrlResponse } from './api/shortUrlApi';
import { ErrorMessage } from './components/ErrorMessage';
import { ShortenForm } from './components/ShortenForm';
import { toDisplayError, type DisplayError } from './utils/apiErrorMessage';

export function App() {
  const [result, setResult] = useState<ShortUrlResponse | null>(null);
  const [error, setError] = useState<DisplayError | null>(null);
  const [loading, setLoading] = useState(false);

  async function handleSubmit(url: string) {
    setLoading(true);
    setError(null);
    try {
      setResult(await createShortUrl(url));
    } catch (e) {
      setResult(null);
      setError(toDisplayError(e));
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="container">
      <h1>URL Shortener</h1>
      <ShortenForm loading={loading} onSubmit={handleSubmit} />
      {error && <ErrorMessage message={error.message} detail={error.detail} />}
      {/* Minimal result until ShortUrlResult (T-14) replaces it. */}
      {result && (
        <section className="result" aria-labelledby="result-heading">
          <h2 id="result-heading">Twój krótki link</h2>
          <a href={result.shortUrl} target="_blank" rel="noopener noreferrer">
            {result.shortUrl}
          </a>
        </section>
      )}
    </main>
  );
}
