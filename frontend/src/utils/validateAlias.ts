export const ALIAS_PATTERN = /^[a-zA-Z0-9_-]{3,30}$/;

/** Subset of the reserved words for instant client-side feedback; the backend keeps the full, authoritative (configurable) list. */
export const RESERVED_ALIASES = ['api', 'admin', 'actuator', 'assets'];

export const INVALID_ALIAS_MESSAGE =
  'Alias musi mieć od 3 do 30 znaków i może zawierać tylko litery (bez polskich znaków), cyfry, „-” i „_”.';
export const RESERVED_ALIAS_MESSAGE = 'Ten alias jest zarezerwowany, wybierz inny.';

/** `alias: undefined` means the field was left empty and the backend should generate a code. */
export type AliasValidationResult = { ok: true; alias: string | undefined } | { ok: false; message: string };

export function validateAlias(input: string): AliasValidationResult {
  const trimmed = input.trim();
  if (trimmed === '') {
    return { ok: true, alias: undefined };
  }
  if (!ALIAS_PATTERN.test(trimmed)) {
    return { ok: false, message: INVALID_ALIAS_MESSAGE };
  }
  if (RESERVED_ALIASES.includes(trimmed.toLowerCase())) {
    return { ok: false, message: RESERVED_ALIAS_MESSAGE };
  }
  return { ok: true, alias: trimmed };
}
