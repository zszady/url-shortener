---
name: frontend-testing
description: Jak pisać i uruchamiać testy frontendu URL Shortenera (Vitest, React Testing Library, user-event, jest-dom, jsdom). Obejmuje konfigurację, zapytania po roli i etykiecie, mockowanie fetch i navigator.clipboard, kod asynchroniczny, timery i typowe pułapki. Używaj przy dodawaniu testów komponentów, hooków i klienta API, przy naprawianiu czerwonych lub niestabilnych testów oraz przy review testów frontendu. Także gdy „npm test nie przechodzi”, test zgłasza „act(...)” albo „Unable to find an element”.
---

# Testy frontendu

## Co testujemy
Testujemy **zachowanie widoczne dla użytkownika**, nie szczegóły implementacji. Test ma przejść po refaktoryzacji, jeśli działanie się nie zmieniło. Nie sprawdzaj wewnętrznego stanu komponentu, nazw klas CSS ani tego, ile razy się wyrenderował.

| Co | Jak |
|---|---|
| `validateUrl`, inne funkcje w `utils/` | zwykłe testy jednostkowe, `it.each` dla listy przypadków |
| `api/shortUrlApi.ts` | mock `fetch`, sprawdzenie wyniku i `ApiError` |
| komponenty | `render` + `userEvent` + zapytania po roli/etykiecie |
| `App` | przepływ: wpisz → skróć → wynik / błąd, z zamockowanym `fetch` |
| hooki (`useRecentLinks`) | przez komponent, który ich używa, albo `renderHook` |

Minimalny zestaw z `docs/architecture.md` §10 pkt 4: wysłanie formularza, stan ładowania, wynik z linkiem, „Kopiuj” → „Skopiowano!”, błąd walidacji klienta, błąd z API (`detail`).

## Konfiguracja (T-04)
- `vite.config.ts`: `test: { environment: 'jsdom', setupFiles: './src/setupTests.ts' }`. Jeśli plik importuje `defineConfig` z `vite`, a TypeScript nie zna pola `test`, użyj `defineConfig` z `vitest/config`.
- `src/setupTests.ts`:
  ```ts
  import '@testing-library/jest-dom/vitest';
  import { cleanup } from '@testing-library/react';
  import { afterEach, vi } from 'vitest';

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });
  ```
  RTL sprząta DOM automatycznie tylko przy `globals: true`. Jawne `cleanup()` działa niezależnie od tej opcji, a bez sprzątania elementy z poprzedniego testu zostają w DOM i zapytania znajdują duplikaty.
- Skrypt `"test": "vitest run"` (jednorazowo, dla CI). Tryb obserwowania: `npx vitest`.

## Zapytania (od najlepszego)
1. `getByRole('button', { name: 'Skróć' })`, `getByRole('link', { name: /http/ })`, `getByRole('alert')`
2. `getByLabelText('Adres URL')`
3. `getByText(...)` dla treści niebędącej kontrolką
4. `getByTestId` tylko w ostateczności

Zapytania po roli i etykiecie testują przy okazji dostępność: jeśli test nie znajduje przycisku po nazwie, czytnik ekranu też go nie znajdzie.
- `getBy...`: element musi być teraz. `queryBy...`: do sprawdzania, że czegoś **nie ma** (`expect(screen.queryByRole('alert')).not.toBeInTheDocument()`). `findBy...`: czeka na pojawienie się elementu (kod asynchroniczny).
- Asercje z jest-dom: `toBeInTheDocument`, `toBeDisabled`, `toHaveAttribute('aria-invalid', 'true')`, `toHaveAccessibleDescription(...)`, `toHaveTextContent`.

## Interakcje: `userEvent`
```ts
const user = userEvent.setup();
render(<ShortenForm onSubmit={onSubmit} loading={false} />);
await user.type(screen.getByLabelText('Adres URL'), 'https://example.com');
await user.keyboard('{Enter}');
expect(onSubmit).toHaveBeenCalledWith('https://example.com');
```
- Zawsze `userEvent.setup()` na początku testu i `await` przy każdej akcji. Preferuj `userEvent` zamiast `fireEvent`, bo symuluje pełną sekwencję zdarzeń, jak prawdziwy użytkownik.
- Test „Enter wysyła formularz” rób przez `user.keyboard('{Enter}')` albo `user.type(input, 'url{Enter}')`, nie przez kliknięcie.

## Mockowanie `fetch`
```ts
const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(
  new Response(JSON.stringify(body), {
    status: 201,
    headers: { 'Content-Type': 'application/json' },
  }),
);
```
- Błąd API: `status: 400` i `Content-Type: application/problem+json` z ciałem `ProblemDetail`.
- Odpowiedź nie-JSON: `new Response('<html>Bad Gateway</html>', { status: 502 })`.
- Błąd sieci: `mockRejectedValue(new TypeError('Failed to fetch'))`.
- Sprawdzaj też **żądanie**: `expect(fetchMock).toHaveBeenCalledWith('/api/urls', expect.objectContaining({ method: 'POST' }))` oraz treść `body`.
- Przy walidacji klienta sprawdź, że żądanie **nie** wyszło: `expect(fetchMock).not.toHaveBeenCalled()`.
- Stan ładowania: zwróć z mocka obietnicę, którą rozwiążesz ręcznie później. Wtedy możesz sprawdzić, że przycisk jest `disabled`, zanim odpowiedź przyjdzie.
  ```ts
  let resolve!: (r: Response) => void;
  fetchMock.mockReturnValue(new Promise((r) => { resolve = r; }));
  ```

## Schowek (`navigator.clipboard`)
**Pułapka:** `userEvent.setup()` podmienia `navigator.clipboard` na własną atrapę. Mock ustawiony **przed** `setup()` zostanie nadpisany. Ustaw go **po** `setup()`:
```ts
const user = userEvent.setup();
const writeText = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue();
```
Przypadek błędu: `mockRejectedValue(new Error('denied'))` i sprawdzenie komunikatu „Nie udało się skopiować…”.

## Kod asynchroniczny i timery
- Po akcji, która wywołuje żądanie, czekaj na efekt: `await screen.findByRole('link', ...)` albo `await waitFor(() => expect(...))`. W `waitFor` umieszczaj tylko asercje, bez akcji.
- Ostrzeżenie „not wrapped in act(...)” prawie zawsze oznacza, że test nie poczekał na asynchroniczną zmianę stanu (brakuje `findBy`/`waitFor`) albo zakończył się, zanim komponent przestał się aktualizować. Nie owijaj kodu ręcznie w `act`, tylko poczekaj na widoczny skutek.
- „Skopiowano!” znika po ok. 2 s. Do testu tego zniknięcia użyj fałszywych timerów i powiąż je z user-event:
  ```ts
  vi.useFakeTimers({ shouldAdvanceTime: true });
  const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
  // ...
  vi.advanceTimersByTime(2000);
  ```
  Na koniec `vi.useRealTimers()` (w `afterEach`). Bez `advanceTimers` user-event zawiesi się na fałszywych timerach.

## Daty i strefy czasowe
Wynik `Intl.DateTimeFormat` zależy od strefy czasowej i wersji ICU w Node, więc dokładny tekst daty może różnić się lokalnie i w CI. Sprawdzaj, że data się wyświetla (np. zawiera rok), albo ustaw w teście stałą strefę i porównuj z wynikiem tego samego formatera, a nie z ręcznie wpisanym napisem.

## `localStorage` (FR-6)
jsdom ma prawdziwy `localStorage`. Czyść go w `beforeEach` (`localStorage.clear()`). Test odporności: `localStorage.setItem(key, '{zepsuty json')` i sprawdzenie, że aplikacja się renderuje.

## Uruchamianie (katalog `frontend/`)
```
npm test                          # wszystkie testy jednorazowo
npx vitest run src/components     # wybrany katalog
npx vitest                        # tryb obserwowania podczas pracy
```

## Czego unikać
- `it.only`, `it.skip`, `describe.skip` w commitowanym kodzie.
- Snapshotów całych komponentów. Łamią się przy każdej zmianie znaczników i niczego nie mówią o zachowaniu.
- Sprawdzania `className` czy struktury DOM zamiast roli i tekstu.
- Prawdziwych żądań sieciowych w testach. Każdy test, który dotyka API, mockuje `fetch`.
- Testów zależnych od kolejności: każdy test sam przygotowuje mocki i dane.
