import { useRef, useState } from 'react';
import {
  createShortUrl,
  getShortUrl,
  type CreateShortUrlRequest,
  type ShortUrlDetails,
  type ShortUrlResponse,
} from './api/shortUrlApi';
import { ErrorMessage } from './components/ErrorMessage';
import { ShortenForm } from './components/ShortenForm';
import { RecentLinks } from './components/RecentLinks';
import { ShortUrlResult } from './components/ShortUrlResult';
import { useRecentLinks } from './hooks/useRecentLinks';
import { toDisplayError, type DisplayError } from './utils/apiErrorMessage';

export function App() {
  const [result, setResult] = useState<ShortUrlResponse | ShortUrlDetails | null>(null);
  const [error, setError] = useState<DisplayError | null>(null);
  const [loading, setLoading] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [refreshError, setRefreshError] = useState<DisplayError | null>(null);
  // Code currently on screen; async refresh callbacks compare against it to drop stale responses.
  const currentCodeRef = useRef<string | null>(null);
  const recentLinks = useRecentLinks();

  async function handleSubmit(request: CreateShortUrlRequest) {
    // Invalidate in-flight refreshes as soon as a new submit starts, not only when it succeeds.
    currentCodeRef.current = null;
    setLoading(true);
    setError(null);
    setRefreshing(false);
    setRefreshError(null);
    try {
      const created = await createShortUrl(request);
      currentCodeRef.current = created.code;
      setResult(created);
      recentLinks.add(created);
    } catch (e) {
      currentCodeRef.current = null;
      setResult(null);
      setError(toDisplayError(e));
    } finally {
      setLoading(false);
    }
  }

  async function handleRefresh() {
    if (!result || refreshing || loading) {
      return;
    }
    const { code } = result;
    const isCurrent = () => currentCodeRef.current === code;
    setRefreshing(true);
    setRefreshError(null);
    try {
      const details = await getShortUrl(code);
      if (isCurrent()) {
        setResult(details);
      }
    } catch (e) {
      if (isCurrent()) {
        setRefreshError(toDisplayError(e));
      }
    } finally {
      if (isCurrent()) {
        setRefreshing(false);
      }
    }
  }

  // Errors bound to a form field are shown next to that field instead of the global alert.
  const fieldError = error?.field ? error : null;

  return (
    <main className="container">
      <header className="page-header">
        <h1>URL Shortener</h1>
        <p className="page-header__subtitle">Wklej długi adres, a dostaniesz krótki link do udostępnienia.</p>
      </header>
      <ShortenForm
        loading={loading}
        onSubmit={handleSubmit}
        serverError={fieldError}
        onFieldChange={(field) => setError((current) => (current?.field === field ? null : current))}
      />
      {error && !fieldError && <ErrorMessage message={error.message} detail={error.detail} />}
      {result && (
        <ShortUrlResult
          key={result.code}
          result={result}
          refreshing={refreshing}
          refreshDisabled={loading}
          refreshError={refreshError}
          onRefresh={() => void handleRefresh()}
        />
      )}
      <RecentLinks links={recentLinks.links} onClear={recentLinks.clear} />
    </main>
  );
}
