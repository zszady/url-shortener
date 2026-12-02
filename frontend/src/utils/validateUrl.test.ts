import { describe, expect, it } from 'vitest';
import {
  EMPTY_URL_MESSAGE,
  INVALID_URL_MESSAGE,
  MAX_URL_LENGTH,
  TOO_LONG_URL_MESSAGE,
  validateUrl,
} from './validateUrl';

describe('validateUrl', () => {
  it.each([
    ['https://example.com', 'https://example.com/'],
    ['  http://example.com/path?q=1  ', 'http://example.com/path?q=1'],
    ['HTTPS://Example.COM/a', 'https://example.com/a'],
    ['http://localhost:3000', 'http://localhost:3000/'],
    ['https://bücher.de', 'https://xn--bcher-kva.de/'],
    ['https://example.com/a|b', 'https://example.com/a%7Cb'],
    ['https://example.com/?q={a}^`', 'https://example.com/?q=%7Ba%7D%5E%60'],
    ['https://example.com/p[1]?x=a\\b', 'https://example.com/p%5B1%5D?x=a%5Cb'],
    ['https://example.com/#a|b', 'https://example.com/#a%7Cb'],
    ['https://example.com/100%?a=%7C', 'https://example.com/100%25?a=%7C'],
    ['http://example.com./', 'http://example.com./'],
    ['http://1.2.3.4:8080/x', 'http://1.2.3.4:8080/x'],
    ['http://[::1]:8080/', 'http://[::1]:8080/'],
    ['https://e.com/?', 'https://e.com/?'],
    ['https://e.com/a#', 'https://e.com/a#'],
    ['https://e.com/?#', 'https://e.com/?#'],
    ['https://e.com', 'https://e.com/'],
    ['https://e.com:8443?q=|', 'https://e.com:8443/?q=%7C'],
    ['https://user:p%40ss@e.com/a|b', 'https://user:p%40ss@e.com/a%7Cb'],
    ['http://[2001:db8::1]/x?y={z}', 'http://[2001:db8::1]/x?y=%7Bz%7D'],
    ['https://e.com/#a#b', 'https://e.com/#a%23b'],
    ['https://e.com/p?q=1#a#b#c', 'https://e.com/p?q=1#a%23b%23c'],
  ])('accepts %s and normalizes it to %s', (input, expected) => {
    expect(validateUrl(input)).toEqual({ ok: true, url: expected });
  });

  it.each(['', '   '])('rejects empty input %j', (input) => {
    expect(validateUrl(input)).toEqual({ ok: false, message: EMPTY_URL_MESSAGE });
  });

  it.each([
    'example.com',
    'ftp://example.com',
    'javascript:alert(1)',
    'data:text/html,hi',
    'file:///etc/passwd',
    'mailto:a@example.com',
    'http://',
    'https://exa mple.com',
    'https://my_host.example.com',
    'http://a-.example.com',
    'http://-a.example.com',
    'http://example.1a',
    '/relative/path',
  ])('rejects invalid URL %s', (input) => {
    expect(validateUrl(input)).toEqual({ ok: false, message: INVALID_URL_MESSAGE });
  });

  it('accepts a URL of exactly the maximum length', () => {
    const base = 'https://example.com/';
    const url = base + 'a'.repeat(MAX_URL_LENGTH - base.length);
    expect(validateUrl(url)).toEqual({ ok: true, url });
  });

  it('rejects a URL longer than the maximum length', () => {
    const base = 'https://example.com/';
    const url = base + 'a'.repeat(MAX_URL_LENGTH - base.length + 1);
    expect(validateUrl(url)).toEqual({ ok: false, message: TOO_LONG_URL_MESSAGE });
  });

  it('rejects a URL that exceeds the maximum length only after normalization', () => {
    const base = 'https://example.com/';
    const url = base + 'ą'.repeat(MAX_URL_LENGTH - base.length);
    expect(validateUrl(url)).toEqual({ ok: false, message: TOO_LONG_URL_MESSAGE });
  });
});
