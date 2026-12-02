import { useCallback, useEffect, useRef, useState } from 'react';

export type CopyStatus = 'idle' | 'copied' | 'failed';

export const COPY_RESET_MS = 2000;

/** Copies text via the Clipboard API; status returns to `idle` after COPY_RESET_MS. */
export function useCopyToClipboard() {
  const [status, setStatus] = useState<CopyStatus>('idle');
  const timerRef = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);

  useEffect(() => () => clearTimeout(timerRef.current), []);

  const copy = useCallback(async (text: string) => {
    clearTimeout(timerRef.current);
    let next: CopyStatus;
    try {
      // Clipboard API is missing outside a secure context (plain HTTP) and in old browsers.
      if (!navigator.clipboard?.writeText) {
        throw new Error('Clipboard API unavailable');
      }
      await navigator.clipboard.writeText(text);
      next = 'copied';
    } catch {
      next = 'failed';
    }
    setStatus(next);
    timerRef.current = setTimeout(() => setStatus('idle'), COPY_RESET_MS);
  }, []);

  return { status, copy };
}
