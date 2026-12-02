export const MAX_URL_LENGTH = 2048;

export const EMPTY_URL_MESSAGE = 'Wpisz adres URL.';
export const TOO_LONG_URL_MESSAGE = `Adres URL może mieć najwyżej ${MAX_URL_LENGTH} znaków.`;
export const INVALID_URL_MESSAGE = 'Podaj poprawny adres zaczynający się od http:// lub https://.';

export type UrlValidationResult = { ok: true; url: string } | { ok: false; message: string };

const ALLOWED_PROTOCOLS = ['http:', 'https:'];

/**
 * Mirrors the backend ValidUrlValidator (R-1). On success returns the URL to send:
 * `new URL().href`, so IDN hosts are converted to punycode which the backend accepts.
 */
export function validateUrl(input: string): UrlValidationResult {
  const trimmed = input.trim();
  if (trimmed === '') {
    return { ok: false, message: EMPTY_URL_MESSAGE };
  }
  if (trimmed.length > MAX_URL_LENGTH) {
    return { ok: false, message: TOO_LONG_URL_MESSAGE };
  }

  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return { ok: false, message: INVALID_URL_MESSAGE };
  }

  if (!ALLOWED_PROTOCOLS.includes(parsed.protocol) || !isJavaUriHost(parsed.hostname)) {
    return { ok: false, message: INVALID_URL_MESSAGE };
  }

  const normalized = encodeForJavaUri(parsed);
  if (normalized.length > MAX_URL_LENGTH) {
    return { ok: false, message: TOO_LONG_URL_MESSAGE };
  }
  return { ok: true, url: normalized };
}

const IPV4 = /^\d{1,3}(\.\d{1,3}){3}$/;
const DOMAIN_LABEL = /^[a-z0-9]([a-z0-9-]*[a-z0-9])?$/;

/**
 * java.net.URI (RFC 2396) returns no host for names that WHATWG URL accepts, e.g. with '_',
 * labels starting/ending with '-', or a top label starting with a digit. `hostname` is already
 * lowercased and punycoded here.
 */
function isJavaUriHost(hostname: string): boolean {
  if (hostname === '') {
    return false;
  }
  if (hostname.startsWith('[') || IPV4.test(hostname)) {
    return true;
  }
  const labels = (hostname.endsWith('.') ? hostname.slice(0, -1) : hostname).split('.');
  const topLabel = labels[labels.length - 1];
  return labels.every((label) => DOMAIN_LABEL.test(label)) && /^[a-z]/.test(topLabel);
}

// Characters WHATWG URL leaves as-is in path, query or fragment, but java.net.URI rejects.
const URI_UNSAFE_CHARS = /[|^`[\]{}\\]|%(?![0-9a-fA-F]{2})/g;

/** Percent-encodes the part after the host so the backend's java.net.URI can parse it. */
function encodeForJavaUri(url: URL): string {
  // For http(s) WHATWG always serializes a path starting with '/', and '/' is encoded in
  // userinfo, so the first '/' after "scheme://" starts the path. Slicing by
  // pathname/search/hash lengths would break on an empty trailing '?' or '#'.
  const start = url.href.indexOf('/', url.protocol.length + 2);
  const head = url.href.slice(0, start);
  const tail = url.href.slice(start);
  const hashIndex = tail.indexOf('#');
  // java.net.URI allows only one '#' (the fragment delimiter).
  const withSingleHash =
    hashIndex === -1
      ? tail
      : tail.slice(0, hashIndex + 1) + tail.slice(hashIndex + 1).replaceAll('#', '%23');
  const encodedTail = withSingleHash.replace(
    URI_UNSAFE_CHARS,
    (char) => '%' + char.charCodeAt(0).toString(16).toUpperCase().padStart(2, '0'),
  );
  return head + encodedTail;
}
