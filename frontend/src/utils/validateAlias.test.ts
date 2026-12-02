import { describe, expect, it } from 'vitest';
import { INVALID_ALIAS_MESSAGE, RESERVED_ALIAS_MESSAGE, validateAlias } from './validateAlias';

describe('validateAlias', () => {
  it.each(['', '   '])('treats %j as no alias', (input) => {
    expect(validateAlias(input)).toEqual({ ok: true, alias: undefined });
  });

  it.each([
    ['abc', 'abc'],
    ['moj-link', 'moj-link'],
    ['My_Link_2', 'My_Link_2'],
    ['  trimmed  ', 'trimmed'],
    ['a'.repeat(30), 'a'.repeat(30)],
  ])('accepts %j', (input, alias) => {
    expect(validateAlias(input)).toEqual({ ok: true, alias });
  });

  it.each(['ab', 'a'.repeat(31), 'with space', 'zażółć', 'a.b.c', 'a/b/c', 'emoji😀'])(
    'rejects %j',
    (input) => {
      expect(validateAlias(input)).toEqual({ ok: false, message: INVALID_ALIAS_MESSAGE });
    },
  );

  it.each(['api', 'ADMIN', 'Actuator', 'assets'])('rejects reserved word %j case-insensitively', (input) => {
    expect(validateAlias(input)).toEqual({ ok: false, message: RESERVED_ALIAS_MESSAGE });
  });
});
