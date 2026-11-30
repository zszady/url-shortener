---
name: react-frontend
description: Konwencje i dobre praktyki React + TypeScript + Vite dla frontendu URL Shortenera. Obejmuje strukturę katalogów, klienta API na fetch z obsługą ProblemDetail, stan na useState, formularz z walidacją URL, kopiowanie do schowka, dostępność (a11y), responsywny CSS i pułapki Reacta (useEffect, klucze, StrictMode). Używaj przy dodawaniu lub zmianie kodu w frontend/src, przy konfiguracji Vite (proxy /api) i przy review kodu frontendu.
---

# Frontend: React + TypeScript + Vite

Szczegółowy projekt jest w `docs/architecture.md` §8. Trzymaj się nazw plików i komponentów stamtąd. Teksty w UI są po polsku, kod po angielsku.

## Struktura
```
frontend/src/
├── api/shortUrlApi.ts        # typy DTO, ApiError, createShortUrl(), getShortUrl()
├── components/               # ShortenForm, ShortUrlResult, ErrorMessage (+ testy obok)
├── hooks/                    # useCopyToClipboard, później useRecentLinks
├── utils/validateUrl.ts      # walidacja klienta
├── App.tsx                   # stan aplikacji, składa komponenty
├── main.tsx
└── index.css
```
- Test leży obok testowanego pliku: `ShortenForm.tsx` + `ShortenForm.test.tsx`.
- Jeden komponent na plik, nazwany eksport (`export function ShortenForm`), nazwa pliku = nazwa komponentu.
- Komponenty w `components/` nie wołają `fetch`. Robi to `App` przez funkcje z `api/`, a komponent dostaje dane i callbacki w propsach. Dzięki temu komponent łatwo przetestować bez sieci.

## TypeScript
- `strict` z szablonu Vite zostaje włączony. Bez `any`, `@ts-ignore` i `as` „na siłę”. Dane z zewnątrz (JSON z API, `localStorage`) mają typ `unknown`, dopóki ich nie sprawdzisz type guardem.
- Typy DTO odpowiadają dokładnie README §5. Daty z API to `string` (ISO-8601). Na `Date` zamieniaj dopiero przy wyświetlaniu.
- Propsy jako `type XxxProps = { ... }`. Callbacki nazywaj `onXxx` (`onSubmit`, `onRefresh`).

## Klient API (`api/shortUrlApi.ts`)
- Cienka warstwa na `fetch`, ścieżka względna `/api/urls`. **Nigdy** `http://localhost:8080` w kodzie: w dev żądanie obsłuży proxy Vite, a w innych środowiskach adres się zmieni.
- **`fetch` nie rzuca wyjątku przy `4xx`/`5xx`.** Sprawdzaj `response.ok`. Wyjątek leci tylko przy błędzie sieci (`TypeError`).
- Każdy błąd kończy się `ApiError` (`status`, `title`, `detail`):
  - odpowiedź z `ProblemDetail` (`Content-Type: application/problem+json`): przepisz `detail` z serwera,
  - odpowiedź bez JSON-a (np. HTML z proxy przy wyłączonym backendzie, `502`/`504`): ogólny komunikat „Serwer jest niedostępny, spróbuj ponownie”,
  - błąd sieci: `ApiError` ze `status = 0` i tym samym ogólnym komunikatem.
- Parsuj JSON w `try/catch`. Nie zakładaj, że ciało błędu ma poprawny kształt.
- `POST` wysyła `JSON.stringify({ url })` z nagłówkiem `Content-Type: application/json`.

Komunikat `detail` z backendu jest po angielsku (R-10), a UI po polsku. Jeśli zadanie tego wymaga, mapuj znane statusy na polskie komunikaty (`400` → „Podany adres URL jest niepoprawny”) i pokazuj `detail` jako uzupełnienie. Gdy plan mówi tylko „wyświetl `detail`”, wyświetl `detail` i zgłoś tę niespójność w raporcie.

## Stan i dane
- `useState` w `App`: `result`, `error`, `loading`. Bez Reduxa, Zustanda i React Query (`architecture.md` §12).
- **Nie przechowuj w stanie tego, co da się wyliczyć** z innych wartości. Wylicz to w trakcie renderu.
- **`useEffect` nie służy do reagowania na zdarzenia.** Żądanie po kliknięciu „Skróć” wysyłasz w handlerze `onSubmit`, nie w efekcie zależnym od stanu. Efekt jest do synchronizacji z czymś zewnętrznym (timer, `localStorage`) i zawsze sprząta po sobie (`clearTimeout` w funkcji zwracanej z efektu).
- `StrictMode` w dev uruchamia efekty dwa razy. To celowe: jeśli coś się wtedy psuje, efekt nie sprząta po sobie.
- Przy nowym wysłaniu formularza wyczyść poprzedni `error`. Gdy przychodzi nowy `result`, zresetuj stan „Skopiowano!”.
- Klucze list (`key`) to stabilne identyfikatory (`code`), nigdy indeks tablicy, gdy lista może się zmieniać (FR-6).

## Formularz i walidacja (`ShortenForm`, `validateUrl`)
- Prawdziwy `<form onSubmit>`, więc Enter działa sam. W handlerze `event.preventDefault()`.
- Kontrolowany input: `value` + `onChange`.
- `validateUrl` odzwierciedla R-1: `trim()`, długość 1–2048, `new URL()` w `try/catch`, protokół `http:` lub `https:`, niepusty `hostname`. Zwraca komunikat błędu albo `null`. Walidacja klienta to tylko wygoda użytkownika. Źródłem prawdy jest backend, więc błąd `400` z API też trzeba obsłużyć.
- Wysyłasz wartość po `trim()`. Przy błędzie walidacji klienta żądanie **nie** wychodzi.
- Pole: `<label htmlFor>`, `type="url"` + `noValidate` na formularzu (własne komunikaty zamiast dymków przeglądarki), `aria-invalid` i `aria-describedby` wskazujące komunikat błędu.
- Podczas ładowania przycisk ma `disabled` i tekst lub `aria-busy`, który mówi, że trwa wysyłanie. To także chroni przed podwójnym wysłaniem.

## Wynik, kopiowanie, statystyki (`ShortUrlResult`)
- Krótki link: `<a href={shortUrl} target="_blank" rel="noopener noreferrer">`. `rel` blokuje dostęp otwartej strony do `window.opener`.
- **`originalUrl` pokazuj jako tekst, nie jako link.** Przekierowanie i tak idzie przez backend, a tekst nie wykona nic niebezpiecznego. Nigdy nie używaj `dangerouslySetInnerHTML`.
- Kopiowanie: `await navigator.clipboard.writeText(shortUrl)` w `try/catch`. Clipboard API działa tylko w bezpiecznym kontekście (`https` albo `localhost`). Przy błędzie pokaż „Nie udało się skopiować, zaznacz link ręcznie”. „Skopiowano!” znika po ok. 2 s, a timer jest czyszczony przy odmontowaniu.
- Data: `new Intl.DateTimeFormat('pl-PL', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(createdAt))`.
- „Odśwież” woła `getShortUrl(code)`, ma własny stan ładowania i obsługę błędu.

## Dostępność (a11y)
- Elementy semantyczne: `<main>`, `<h1>`, `<form>`, `<button type="submit">`, `<a>`. Bez klikalnych `<div>`.
- Każde pole ma widoczną etykietę (`<label>`), a nie tylko `placeholder`.
- Błędy API: `role="alert"`. Potwierdzenia („Skopiowano!”): `aria-live="polite"`. Region live musi istnieć w DOM przed zmianą tekstu, bo inaczej czytnik ekranu go nie ogłosi.
- Widoczny focus: nie usuwaj `outline` bez zamiennika (`:focus-visible`).
- Kontrast tekstu minimum 4.5:1. Informacja nie może być przekazana wyłącznie kolorem (błąd = kolor + tekst).
- Cały przepływ musi działać samą klawiaturą: Tab, Enter, Spacja.

## CSS i responsywność
- Zwykły CSS w `index.css`, bez frameworków. Zmienne kolorów w `:root`.
- Jedna kolumna, kontener z `max-width` (np. `40rem`) i `margin-inline: auto`, odstępy w `rem`.
- Długie URL-e łam: `overflow-wrap: anywhere`, żeby nie rozpychały układu na telefonie.
- Mobile first: style bazowe dla wąskiego ekranu, `@media (min-width: ...)` tylko gdy desktop naprawdę potrzebuje zmian.

## Vite i konfiguracja
- Proxy w `vite.config.ts`: `server.proxy['/api'] = 'http://localhost:8080'`. To ono sprawia, że w dev żądania są same-origin i nie potrzeba CORS.
- Krótki link (`shortUrl`) wskazuje bezpośrednio na backend (`APP_BASE_URL`), nie na frontend. Frontend nie obsługuje `/{code}`.
- Zmienne środowiskowe frontendu muszą mieć prefiks `VITE_` i trafiają do przeglądarki. Żadnych sekretów.

## Lista kontrolna przed oddaniem
- [ ] Brak `any`, `@ts-ignore`, `eslint-disable`; `npm run lint` i `npm run build` zielone.
- [ ] Klient API: ścieżka względna, `response.ok`, każdy błąd jako `ApiError`, nie-JSON i błąd sieci obsłużone.
- [ ] Brak `fetch` w komponentach prezentacyjnych; brak żądań wysyłanych z `useEffect` w reakcji na kliknięcie.
- [ ] Formularz: Enter działa, pusty i niepoprawny URL nie wysyła żądania, przycisk zablokowany podczas ładowania.
- [ ] Etykiety, `aria-invalid`/`aria-describedby`, `role="alert"`, `aria-live`, widoczny focus.
- [ ] Teksty UI po polsku; długie URL-e nie psują układu na telefonie.
