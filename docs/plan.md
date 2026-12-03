# Plan działania – URL Shortener

> Plan oparty na `README.md` i `docs/architecture.md`. Każde zadanie = jeden branch i jeden PR (0,5–2 dni pracy). Odhaczaj checkboxy w miarę postępów – agent architect zachowa je przy aktualizacji.

**Stan wyjściowy (2026-11-30):** w repo był tylko `README.md`. Brak `.gitignore`, `CLAUDE.md`, kodu backendu i frontendu, docker-compose i CI. Zaczynamy od M0.

**Stan obecny (2026-12-03):** wszystkie zadania T-01…T-24 są zrealizowane.

**Zasady pracy z branchami:**
- Branch od aktualnego `main`, nazwa jak w zadaniu, małe commity z opisowymi wiadomościami.
- PR z krótkim opisem „co i dlaczego” + odhaczona Definition of Done. Merge tylko przy zielonym CI (od T-05).
- Każda zmiana schematu bazy = nowy changeset Liquibase, nigdy edycja istniejącego.

## 1. Kamienie milowe

| Kamień | Cel | Zadania |
|--------|-----|---------|
| **M0 – Fundamenty** | Repo gotowe do pracy: higiena, baza w Dockerze, szkielety BE/FE, zielone CI. | T-01 … T-05 |
| **M1 – MVP backend** | Działające API: tworzenie linku, przekierowanie z licznikiem, statystyki, błędy, walidacja. | T-06 … T-11 |
| **M2 – MVP frontend** | Jeden ekran: formularz, wynik, kopiowanie, statystyki, błędy. | T-12 … T-14 |
| **M3 – Jakość i domknięcie MVP** | Pokrycie ≥ 80%, logi, pomiar NFR-1, przegląd dostępności i bezpieczeństwa, dokumentacja. | T-15 … T-17 |
| **M4+ – Po MVP** | FR-4 alias, FR-5 wygasanie, FR-6 lista ostatnich, NFR-4 rate limiting. | T-18 … T-21 |

---

## 2. Zadania

### M0 – Fundamenty


#### T-02: PostgreSQL w docker-compose
- **Branch:** `chore/docker-compose-postgres`
- **Kroki:**
  1. `docker-compose.yml` z serwisem `postgres` (obraz PostgreSQL 16 – tag sprawdź na Docker Hub), baza `urlshortener`, użytkownik/hasło jak domyślne w README, port `5432`, nazwany wolumen, `healthcheck` (`pg_isready`).
  2. Opcjonalnie `.env.zsz` z domyślnymi zmiennymi.
- **Pliki:** `docker-compose.yml`, (`.env.zsz`).
- **Definition of Done:**
  - [x] `docker compose up -d postgres` startuje, `docker compose ps` pokazuje `healthy`
  - [x] Połączenie np. z IntelliJ Database / `psql` działa
  - [x] Dane przetrwają `docker compose down` + `up` (wolumen)
- **Testy:** ręczna weryfikacja połączenia.
- **Zależności:**
- **Uwaga (T-24):** compose rozszerzono o backend i frontend. Domyślne hasło zastąpiły wymagane `DB_USER`/`DB_PASSWORD` z `.env`, a port to teraz `127.0.0.1:5432`. Aktualny opis jest w T-24 i README §10.

#### T-03: Szkielet backendu
- **Branch:** `chore/backend-skeleton`
- **Kroki:**
  1. Wygenerować projekt na start.spring.io: Gradle – Groovy, Java, Spring Boot 4.x, Java 21; zależności: Spring Web, Spring Data JPA, Validation, Actuator, Liquibase Migration, PostgreSQL Driver, Testcontainers. Rozpakować do `backend/`.
  2. Porównać wygenerowany `build.gradle` z README; wkleić faktyczną listę zależności do README (luka #2).
  3. `application.yml` zgodnie z `architecture.md` §5 (zmienne środowiskowe, `ddl-auto: validate`, `open-in-view: false`, `problemdetails.enabled`, Actuator tylko `health`).
  4. Pusty `db.changelog-master.yaml` (Liquibase musi mieć changelog, żeby kontekst wstał) – decyzja `includeAll` vs `include` (luka #18).
  5. Test `contextLoads` z Testcontainers (`@ServiceConnection`) – kontener w klasie/konfiguracji współdzielonej przez przyszłe testy.
- **Pliki:** `backend/**` (w tym `gradlew`, `gradle/wrapper/`, `settings.gradle`, `build.gradle`, `application.yml`, `db/changelog/db.changelog-master.yaml`, klasa aplikacji, test).
- **Definition of Done:**
  - [x] `./gradlew build` przechodzi lokalnie (z uruchomionym Dockerem)
  - [x] `./gradlew bootRun` + `GET http://localhost:8080/actuator/health` → `{"status":"UP"}`
  - [x] Brak Kotlina (także `build.gradle`, nie `build.gradle.kts`)
  - [x] Żadnych haseł na sztywno poza domyślnymi lokalnymi w placeholderach
- **Testy:** `contextLoads` na Testcontainers.
- **Zależności:** T-02
- **Do nauki:** Spring Boot auto-configuration i `application.yml` z placeholderami `${VAR:default}`; Testcontainers `@ServiceConnection`.

#### T-04: Szkielet frontendu
- **Branch:** `chore/frontend-skeleton`
- **Kroki:**
  1. `npm create vite@latest frontend -- --template react-ts`.
  2. Skonfigurować ESLint (szablon Vite go zawiera – sprawdź skrypt `lint`).
  3. Dodać Vitest + React Testing Library + `@testing-library/jest-dom` + `@testing-library/user-event` + `jsdom`; skrypt `"test": "vitest run"`.
  4. `vite.config.ts`: `server.proxy['/api'] → http://localhost:8080`; konfiguracja testów (`environment: 'jsdom'`, plik setup).
  5. Wyczyścić demo z szablonu, zostawić `App.tsx` z nagłówkiem „URL Shortener”.
- **Pliki:** `frontend/**` (`package.json`, `package-lock.json`, `vite.config.ts`, `tsconfig*.json`, `eslint.config.js`, `src/App.tsx`, `src/App.test.tsx`, `src/setupTests.ts`).
- **Definition of Done:**
  - [x] `npm run dev` pokazuje stronę na `:5173`
  - [x] `npm run lint`, `npm test`, `npm run build` przechodzą
  - [x] `package-lock.json` zacommitowany (potrzebny do `npm ci`)
- **Testy:** smoke test – `App` renderuje nagłówek.
- **Zależności:** T-01

#### T-05: CI w GitHub Actions
- **Branch:** `chore/ci`
- **Kroki:**
  1. `.github/workflows/ci.yml`: trigger `push` + `pull_request`; joby `backend` i `frontend` wg `architecture.md` §11 (setup-java 21 Temurin, `gradle/actions/setup-gradle`, `./gradlew build`; setup-node z `node-version-file: frontend/.nvmrc` i cache npm, `npm ci && npm run lint && npm test && npm run build`).
  2. Upload raportów testów przy porażce.
  3. W ustawieniach GitHub: ochrona `main` (wymagany PR i zielone oba joby).
- **Pliki:** `.github/workflows/ci.yml`.
- **Definition of Done:**
  - [x] Oba joby zielone na PR
  - [x] Testcontainers działa w CI (test `contextLoads` przechodzi)
  - [x] Drugi przebieg korzysta z cache (krótszy czas)
  - [x] Branch protection na `main` włączona
- **Testy:** celowo zepsuty test na osobnym branchu → CI czerwone (sprawdzenie, że CI naprawdę pilnuje).
- **Zależności:** T-03, T-04
- **Do nauki:** składnia workflow GitHub Actions (`jobs`, `defaults.run.working-directory`), cache zależności.

### M1 – MVP backend

#### T-06: Schemat bazy, encja i repozytorium
- **Branch:** `feat/db-schema-short-url`
- **Kroki:**
  1. `db/changelog/changes/001-create-short-url.yaml` wg README + nazwane constrainty (`pk_short_url`, `uq_short_url_code`) + sekcja `rollback`.
  2. Encja `model/ShortUrl` (`IDENTITY`, `Instant` dla dat, `clickCount` `long`).
  3. `repository/ShortUrlRepository`: `findByCode`, `existsByCode`, `incrementClickCount` (`@Modifying @Query`, zwraca `int`).
- **Pliki:** changeset, `ShortUrl.java`, `ShortUrlRepository.java`, test repozytorium.
- **Definition of Done:**
  - [x] Aplikacja startuje z `ddl-auto=validate` (encja zgodna ze schematem)
  - [x] Tabela `databasechangelog` zawiera changeset `001-create-short-url`
  - [x] `incrementClickCount` działa atomowo
- **Testy:** `@DataJpaTest` (z Testcontainers, bez podmiany na bazę embedded) – zapis/odczyt po kodzie, unikalność `code` (drugi zapis → wyjątek), `incrementClickCount` zwiększa o 1 i zwraca 0 dla nieistniejącego kodu.
- **Zależności:** T-03
- **Do nauki:** changesety Liquibase i tabela `DATABASECHANGELOG`; `@Modifying` + kontekst persystencji (`clearAutomatically`).

#### T-07: Generator kodów
- **Branch:** `feat/code-generator`
- **Kroki:**
  1. Interfejs `CodeGenerator` + `RandomBase62CodeGenerator` (`SecureRandom`, długość z `AppProperties`, domyślnie 7).
  2. `config/AppProperties` (`@ConfigurationProperties("app")`: `baseUrl`, `code.length`, `cors.allowedOrigins`).
- **Pliki:** `service/CodeGenerator.java`, `service/RandomBase62CodeGenerator.java`, `config/AppProperties.java`, testy.
- **Definition of Done:**
  - [x] Kod ma dokładnie 7 znaków z `[a-zA-Z0-9]`
  - [x] Generator jest beanem wstrzykiwanym przez interfejs (podmienialny w testach)
- **Testy:** jednostkowe – długość, alfabet (np. 10 000 losowań), brak powtórzeń w małej próbie.
- **Zależności:** T-03
- **Do nauki:** `SecureRandom` vs `Random`; `@ConfigurationProperties` z rekordami.

#### T-08: Walidacja URL (NFR-2, NFR-3)
- **Branch:** `feat/url-validation`
- **Kroki:**
  1. Adnotacja `@ValidUrl` + `ValidUrlValidator` (trim, parsowanie `URI`, schemat `http`/`https`, niepusty host).
  2. `UrlPolicy` (serwis): odrzuca host równy hostowi `APP_BASE_URL` (luka #7) → `InvalidUrlException`.
- **Pliki:** `dto/validation/ValidUrl.java`, `dto/validation/ValidUrlValidator.java`, `service/UrlPolicy.java`, `exception/InvalidUrlException.java`, testy.
- **Definition of Done:**
  - [x] Odrzucane: `javascript:alert(1)`, `data:...`, `file:///etc/passwd`, `ftp://x`, `example.com` (bez schematu), `http://` (bez hosta), > 2048 znaków, URL wskazujący na `APP_BASE_URL`
  - [x] Akceptowane: `http://`/`https://` z hostem, z query i fragmentem, `HTTPS://` (wielkie litery)
- **Testy:** jednostkowe `@ParameterizedTest` dla walidatora i polityki.
- **Zależności:** T-07 (AppProperties)
- **Do nauki:** własne `ConstraintValidator`; budowa `java.net.URI` i wyjątek `URISyntaxException`.

#### T-09: Tworzenie linku – `POST /api/urls`
- **Branch:** `feat/create-short-url-api`
- **Kroki:**
  1. DTO: `CreateShortUrlRequest(@NotBlank @Size(max=2048) @ValidUrl String url)`, `ShortUrlResponse(code, shortUrl, originalUrl, createdAt)`. `trim()` pola `url` w kompaktowym konstruktorze `CreateShortUrlRequest` (zobowiązanie z review T-08, R4).
  2. `ShortUrlService.create`: polityka URL → pętla max 5 prób (`existsByCode` + `saveAndFlush`, łapanie `DataIntegrityViolationException`) → `CodeGenerationException`.
  3. `ShortUrlApiController` → `201 Created` + nagłówek `Location: /api/urls/{code}`.
  4. `GlobalExceptionHandler` (`@RestControllerAdvice`, `ProblemDetail`) – mapowanie z `architecture.md` §5 (400, 503, 500).
  5. Log `INFO` „utworzono link” (kod, host docelowy).
- **Pliki:** `dto/*`, `service/ShortUrlService.java`, `controller/ShortUrlApiController.java`, `exception/*`, testy.
- **Definition of Done:**
  - [x] `curl -X POST localhost:8080/api/urls -H 'Content-Type: application/json' -d '{"url":"https://example.com"}'` → `201` z poprawnym JSON
  - [x] Niepoprawny URL / pusty body / zły JSON → `400` w formacie `ProblemDetail` z `detail` po angielsku
  - [x] Kolizja kodu obsłużona, po 5 porażkach `503`
  - [x] `shortUrl` budowany z `APP_BASE_URL`
- **Testy:**
  - jednostkowe serwisu (Mockito): sukces, 1 kolizja → retry, 5 kolizji → wyjątek, polityka NFR-3;
  - `@WebMvcTest`: 201, 400 (walidacja, zły JSON), 503;
  - integracyjny (Testcontainers): `POST` → `201` i rekord w bazie.
- **Zależności:** T-06, T-07, T-08
- **Do nauki:** `ProblemDetail` i `ResponseEntityExceptionHandler`; zachowanie transakcji po wyjątku (rollback-only).

#### T-10: Przekierowanie – `GET /{code}`
- **Branch:** `feat/redirect`
- **Kroki:**
  1. `ShortUrlService.resolveForRedirect(code)` (`@Transactional`): `findByCode` → `incrementClickCount` → `originalUrl`; brak → `ShortUrlNotFoundException`.
  2. `RedirectController`: `@GetMapping("/{code:[a-zA-Z0-9_-]{3,30}}")`, `302` + `Location` + `Cache-Control: no-store`.
  3. `HEAD /{code}` nie zwiększa licznika (luka #9).
  4. Handler: `ShortUrlNotFoundException` → `404`.
  5. `ShortUrl.create`: `Instant.now(clock).truncatedTo(ChronoUnit.MICROS)`, żeby `createdAt` z `POST` i z bazy było identyczne (PostgreSQL trzyma mikrosekundy; review T-09, R3).
- **Pliki:** `controller/RedirectController.java`, `service/ShortUrlService.java`, `exception/ShortUrlNotFoundException.java`, testy.
- **Definition of Done:**
  - [x] Wejście w przeglądarce na krótki link otwiera oryginalną stronę
  - [x] Nieistniejący kod → `404` ProblemDetail
  - [x] `/actuator/health` i `/api/urls/...` nadal działają; `/favicon.ico` nie trafia do `RedirectController`
  - [x] Licznik rośnie o 1 na każde `GET`, nie rośnie na `HEAD`
- **Testy:**
  - jednostkowe serwisu: istnieje / nie istnieje;
  - `@WebMvcTest`: 302 + nagłówki, 404, routing `/favicon.ico`;
  - integracyjny: `302` i `click_count` +1; **test współbieżności** – np. 50 równoległych żądań → `click_count = 50`.
- **Zależności:** T-09
- **Do nauki:** dopasowywanie ścieżek w Spring MVC (`PathPattern`, regex w `{zmienna:...}`); race condition i „lost update”.

#### T-11: Statystyki – `GET /api/urls/{code}`
- **Branch:** `feat/url-details-api`
- **Kroki:**
  1. `ShortUrlDetailsResponse(code, shortUrl, originalUrl, createdAt, clickCount, expiresAt)`.
  2. `ShortUrlService.getDetails(code)`; endpoint w `ShortUrlApiController`.
  3. Konfiguracja CORS dla `/api/**` (`WebConfig`, origin z `app.cors.allowed-origins`) – NFR-5.
- **Pliki:** `dto/ShortUrlDetailsResponse.java`, `controller/ShortUrlApiController.java`, `config/WebConfig.java`, testy.
- **Definition of Done:**
  - [x] `200` z polami zgodnymi z README (`expiresAt: null`), daty w ISO-8601 UTC
  - [x] Nieistniejący kod → `404`
  - [x] Preflight `OPTIONS` z originem `http://localhost:5173` → dozwolony; z innym originem → odrzucony
- **Testy:** `@WebMvcTest` (200, 404, CORS), integracyjny: utworzenie → 2× przekierowanie → `clickCount = 2`.
- **Zależności:** T-10
- **Do nauki:** CORS i żądania preflight; serializacja `Instant` w Jacksonie.

### M2 – MVP frontend

#### T-12: Klient API
- **Branch:** `feat/frontend-api-client`
- **Kroki:**
  1. `src/api/shortUrlApi.ts`: typy `ShortUrlResponse`, `ShortUrlDetails`, `ProblemDetail`; funkcje `createShortUrl(url)`, `getShortUrl(code)` na `fetch`; klasa `ApiError` (status, title, detail).
  2. Obsługa: odpowiedź nie-JSON / błąd sieci → `ApiError` z ogólnym komunikatem.
- **Pliki:** `frontend/src/api/shortUrlApi.ts`, `shortUrlApi.test.ts`.
- **Definition of Done:**
  - [x] Funkcje mają pełne typy TS (bez `any`)
  - [x] Błędy API zawsze kończą się `ApiError` z czytelnym `detail`
- **Testy:** Vitest z mockiem `fetch` – sukces 201, błąd 400 z ProblemDetail, błąd sieci.
- **Zależności:** T-04, T-11 (kontrakt API)
- **Do nauki:** `fetch` i `response.ok`; `vi.fn()`/`vi.spyOn(globalThis, 'fetch')`.

#### T-13: Formularz skracania
- **Branch:** `feat/shorten-form`
- **Kroki:**
  1. `utils/validateUrl.ts` (puste pole, `new URL()`, protokół http/https).
  2. `components/ShortenForm.tsx`: `<form>`, `<label>`, input, „Skróć”, stan ładowania (przycisk zablokowany), błąd walidacji klienta (`aria-invalid`, `aria-describedby`).
  3. `components/ErrorMessage.tsx` (`role="alert"`) dla błędów API.
  4. Stan w `App.tsx` (`useState`: `result`, `error`, `loading`).
- **Pliki:** `src/utils/validateUrl.ts`, `src/components/ShortenForm.tsx`, `src/components/ErrorMessage.tsx`, `src/App.tsx`, testy.
- **Definition of Done:**
  - [x] Enter wysyła formularz; pusty/niepoprawny URL nie wysyła żądania i pokazuje komunikat
  - [x] Podczas ładowania przycisk jest zablokowany
  - [x] Błąd z API (`detail`) wyświetla się czytelnie
- **Testy:** RTL – walidacja klienta, wysłanie (mock API), stan ładowania, błąd API; jednostkowe `validateUrl`.
- **Zależności:** T-12
- **Do nauki:** formularze kontrolowane w React; zapytania RTL po roli i etykiecie (`getByRole`, `getByLabelText`).

#### T-14: Wynik, kopiowanie i statystyki
- **Branch:** `feat/result-copy-stats`
- **Kroki:**
  1. `components/ShortUrlResult.tsx`: klikalny krótki link (`target="_blank" rel="noopener noreferrer"`), przycisk „Kopiuj” → „Skopiowano!” na ~2 s (`aria-live`), fallback przy błędzie Clipboard API.
  2. Sekcja statystyk (oryginalny URL, data utworzenia sformatowana lokalnie, liczba kliknięć) + „Odśwież” (`getShortUrl`) – luka #3.
  3. Responsywny CSS (jedna kolumna, `max-width`, kontrast).
- **Pliki:** `src/components/ShortUrlResult.tsx`, (`src/hooks/useCopyToClipboard.ts`), `src/index.css`, testy.
- **Definition of Done:**
  - [x] Pełny przepływ działa ręcznie: wklej → skróć → kopiuj → otwórz link → odśwież statystyki (licznik +1)
  - [x] Układ poprawny na szerokości telefonu (DevTools) i desktopie
  - [x] Całość obsługiwana samą klawiaturą (Tab, Enter, Spacja)
- **Testy:** RTL – wyświetlenie wyniku, „Kopiuj” → „Skopiowano!” (mock `navigator.clipboard`), odświeżenie statystyk.
- **Zależności:** T-13
- **Do nauki:** Clipboard API i bezpieczny kontekst; `aria-live`.

### M3 – Jakość i domknięcie MVP

#### T-15: Pokrycie testami i bramka jakości
- **Branch:** `test/coverage-gate`
- **Kroki:**
  1. Plugin `jacoco` w `build.gradle`; raport HTML; `jacocoTestCoverageVerification` z regułą ≥ 80% (linie/gałęzie) dla pakietu `service`; podpięcie pod `check`.
  2. Uzupełnić brakujące testy serwisu (gałęzie błędów).
  3. Opcjonalnie: raport pokrycia frontendu (`vitest --coverage`) – bez progu.
- **Pliki:** `backend/build.gradle`, testy w `backend/src/test/**`.
- **Definition of Done:**
  - [x] `./gradlew build` failuje, gdy pokrycie `service` < 80%
  - [x] Aktualne pokrycie ≥ 80%, CI zielone
- **Testy:** brakujące przypadki serwisu.
- **Zależności:** T-11
- **Do nauki:** JaCoCo w Gradle – raport vs verification; pokrycie linii vs gałęzi.

#### T-16: Logowanie i obserwowalność
- **Branch:** `chore/structured-logging`
- **Kroki:**
  1. Structured logging Spring Boot (np. `logging.structured.format.console` w profilu – sprawdź obsługiwane formaty w dokumentacji Boot 4); czytelny format w profilu lokalnym.
  2. Przegląd logów: `INFO` przy tworzeniu (kod, host), `WARN` dla 4xx z walidacji (bez pełnego URL), `ERROR` z wyjątkiem dla 5xx.
  3. Sprawdzić, że Actuator wystawia tylko `health`.
- **Pliki:** `backend/src/main/resources/application.yml` (+ ew. `application-local.yml`), `GlobalExceptionHandler`, `ShortUrlService`.
- **Definition of Done:**
  - [x] Log JSON zawiera poziom, czas, logger, komunikat i kod linku
  - [x] Żaden log nie zawiera pełnego URL-a z query string ani stack trace’a w odpowiedzi HTTP
  - [x] `/actuator/env`, `/actuator/beans` → `404`
- **Testy:** test `@WebMvcTest`/integracyjny – endpointy Actuatora poza `health` niedostępne; opcjonalnie `OutputCaptureExtension` dla logu tworzenia.
- **Zależności:** T-11

#### T-17: Domknięcie MVP – pomiar, przegląd, dokumentacja
- **Branch:** `chore/mvp-wrap-up`
- **Kroki:**
  1. Pomiar NFR-1: np. 1000 żądań `GET /{code}` narzędziem obciążeniowym lub odczyt `http.server.requests` z Actuatora; zapisać wynik p95 w `docs/performance.md`.
  2. Przegląd bezpieczeństwa wg `architecture.md` §9 (checklista).
  3. Przegląd dostępności (Lighthouse / axe DevTools w przeglądarce).
  4. Aktualizacja README (uruchomienie, zmienne, decyzje); ewentualnie tag `v0.1.0`.
- **Pliki:** `README.md`, `docs/performance.md`.
- **Definition of Done:**
  - [x] p95 przekierowania < 50 ms lokalnie (udokumentowane)
  - [x] Wszystkie punkty MVP (README §3) zademonstrowane ręcznie od zera wg README
  - [x] Lighthouse Accessibility bez krytycznych uwag
  - [x] README zgodne ze stanem kodu
- **Testy:** pełny zestaw zielony w CI; ręczny scenariusz end-to-end.
- **Zależności:** T-14, T-15, T-16

### M4+ – Po MVP

#### T-18: Własny alias (FR-4)
- **Branch:** `feat/custom-alias`
- **Kroki:** pole `alias` w `CreateShortUrlRequest` (`@Pattern("[a-zA-Z0-9_-]{3,30}")`); lista zarezerwowanych w `AppProperties` (porównanie case-insensitive); unikalność aliasu rozróżnia wielkość liter; zarezerwowany → `ReservedAliasException` → `400` z `errors[{field:"alias"}]`; zajęty → `AliasAlreadyExistsException` → `409` (także przy wyścigu – `DataIntegrityViolationException` zamieniamy na `409` tylko, gdy `existsByCode(alias)` to potwierdzi); frontend: opcjonalne pole „Własny alias”.
- **Pliki:** DTO, `AppProperties`, `application.yml` (`app.alias.reserved`), `ShortUrlService`, `exception/ReservedAliasException.java`, `exception/AliasAlreadyExistsException.java`, `GlobalExceptionHandler`, `ShortenForm.tsx`, `utils/validateAlias.ts`, `utils/apiErrorMessage.ts`, `api/shortUrlApi.ts`, testy.
- **Definition of Done:**
  - [x] Alias poprawny → `201` z tym kodem; zajęty → `409`; zarezerwowany/niepoprawny → `400`
  - [x] Przekierowanie działa dla aliasu z `-` i `_`
- **Testy:** jednostkowe (walidacja, słowa zarezerwowane), integracyjne (409), RTL (pole aliasu).
- **Zależności:** T-17

#### T-19: Wygasanie linków (FR-5)
- **Branch:** `feat/link-expiration`
- **Kroki:** pole `expiresAt` (`@Future`) w request; `resolveForRedirect` sprawdza `expiresAt` względem `Clock` → `ShortUrlExpiredException` → `410` (bez inkrementacji licznika); `GET /api/urls/{code}` dalej `200` (luka #14); frontend: opcjonalne pole daty.
- **Pliki:** DTO, `ShortUrlService`, `GlobalExceptionHandler`, `config/ClockConfig.java`, komponenty FE, testy.
- **Definition of Done:**
  - [x] Wygasły link → `410`, licznik bez zmian
  - [x] Data w przeszłości przy tworzeniu → `400`
- **Testy:** jednostkowe z `Clock.fixed(...)`, integracyjne (410).
- **Zależności:** T-17
- **Do nauki:** wstrzykiwanie `java.time.Clock` dla testowalności czasu.

#### T-20: Lista ostatnich linków (FR-6)
- **Branch:** `feat/recent-links`
- **Kroki:** hook `useRecentLinks` (localStorage, limit np. 20, odporność na uszkodzony JSON); komponent `RecentLinks` z kopiowaniem; przycisk „Wyczyść”.
- **Pliki:** `src/hooks/useRecentLinks.ts`, `src/components/RecentLinks.tsx`, testy.
- **Definition of Done:**
  - [x] Lista przetrwa odświeżenie strony
  - [x] Uszkodzone dane w localStorage nie wywracają aplikacji
- **Testy:** RTL + jednostkowe hooka (mock localStorage).
- **Zależności:** T-17

#### T-21: Rate limiting (NFR-4)
- **Branch:** `feat/rate-limiting`
- **Kroki:** filtr dla `POST /api/urls` (Bucket4j – sprawdź aktualny artefakt – lub prosta implementacja okna czasowego), limit z konfiguracji (domyślnie 30/min/IP); `429` jako ProblemDetail z `Retry-After`; frontend wyświetla komunikat.
- **Pliki:** `config/RateLimitFilter.java` (lub `filter/`), `AppProperties`, `GlobalExceptionHandler`, testy.
- **Definition of Done:**
  - [x] 31. żądanie w ciągu minuty z jednego IP → `429`
  - [x] `GET /{code}` nie jest limitowany
  - [x] Po `429` UI pokazuje komunikat z czasem z `Retry-After` (ręcznie)
- **Testy:** integracyjne/`MockMvc` z małym limitem z konfiguracji testowej.
- **Zależności:** T-17
- **Do nauki:** algorytm token bucket; dlaczego nie ufać ślepo `X-Forwarded-For`.

#### T-22: Odświeżenie UI
- **Branch:** `feat/ui-refresh`
- **Kroki:**
  1. System design tokens w `:root` (kolory, odstępy, promienie, cienie, typografia z `clamp()`), bez „magicznych” wartości w regułach.
  2. Układ „karta na środku ekranu”: nagłówek z tytułem i podtytułem, formularz (pole + przycisk w linii na desktopie), wynik jako osobna karta, statystyki jako siatka, alert błędu z ikoną/akcentem i tekstem.
  3. Stany hover/active/disabled/loading, tryb ciemny (`prefers-color-scheme: dark`), przejścia wyłączane przy `prefers-reduced-motion: reduce`.
- **Pliki:** `src/index.css`, minimalnie markup w `src/App.tsx`.
- **Definition of Done:**
  - [x] `npm run lint`, `npm test`, `npm run build` zielone, bez nowych zależności npm
  - [x] Kontrast tekstu ≥ 4.5:1 w jasnym i ciemnym motywie (policzony wzorem WCAG)
  - [x] Teksty, role ARIA i etykiety bez zmian (testy przechodzą bez modyfikacji)
  - [x] Brak poziomego scrolla przy 360 px, długie URL-e się łamią
  - [x] Widoczny focus na każdym elemencie, całość obsługiwana klawiaturą
  - [x] Lighthouse Accessibility = 100 w obu motywach
- **Testy:** istniejące testy RTL (zachowanie się nie zmienia); weryfikacja wizualna ręczna.
- **Zależności:** T-14
- **Do nauki:** design tokens i CSS custom properties; `prefers-color-scheme` / `prefers-reduced-motion`; kontrast WCAG.

#### T-23: Zwijane opcje formularza
- **Branch:** `feat/collapsible-options`
- **Kroki:**
  1. Pola „Własny alias” i „Wygasa” w sekcji „Więcej opcji”, domyślnie zwiniętej; pole URL i „Skróć” zawsze widoczne.
  2. Przycisk-przełącznik z `aria-expanded` + `aria-controls`, sekcja z atrybutem `hidden` (wartości zostają w stanie i są wysyłane po zwinięciu); nagłówek pokazuje wypełnione opcje, np. „Więcej opcji (alias)”.
  3. Błąd walidacji klienta lub z API (`409` alias, `400` `alias`/`expiresAt`) sam rozwija sekcję i ustawia fokus na polu z błędem.
  4. Strzałka obracana przez CSS, tylko tokeny z `index.css`, przejście wyłączone przy `prefers-reduced-motion`; stan zwinięcia nie jest zapamiętywany.
- **Pliki:** `src/components/ShortenForm.tsx`, `src/components/ShortenForm.test.tsx`, `src/App.test.tsx`, `src/index.css`.
- **Definition of Done:**
  - [x] `npm run lint`, `npm test`, `npm run build` zielone, bez nowych zależności npm
  - [x] Sekcja domyślnie zwinięta, ukryte pola poza kolejnością Tab
  - [x] Błąd aliasu/daty (klient i API) rozwija sekcję i ustawia fokus na polu
  - [x] Wartości wysyłane także po zwinięciu sekcji
  - [x] Obsługa klawiaturą (Enter/Spacja), widoczny focus, czytnik ogłasza stan rozwinięcia (ręcznie)
  - [x] Brak poziomego scrolla przy 360 px, przejście wyłączone przy `prefers-reduced-motion` (ręcznie)
- **Testy:** RTL: domyślnie zwinięte, rozwijanie myszą i klawiaturą, Tab pomija ukryte pola, auto-rozwinięcie przy błędzie klienta i API, wysyłka po zwinięciu.
- **Zależności:** T-18, T-19
- **Do nauki:** wzorzec disclosure (WAI-ARIA APG); atrybut `hidden` a kolejność Tab; `flushSync` i „dostosowanie stanu przy zmianie propsa” w React.

#### T-24: Pełny stack w Dockerze
- **Branch:** `chore/docker-stack` (zrealizowane w PR #33, poza pierwotnym planem)
- **Kroki:**
  1. `backend/Dockerfile` (JDK → `bootJar` → JRE, użytkownik bez roota) i `frontend/Dockerfile` (`npm ci && npm run build` → nginx), oba z `.dockerignore` wykluczającym `.env`.
  2. `frontend/nginx.conf`: serwuje `dist/`, przekazuje `/api` i krótkie linki do backendu, `Host $http_host`, nadpisywany `X-Forwarded-For`.
  3. `docker-compose.yml`: serwisy `backend` i `frontend` z healthcheckami, porty na `127.0.0.1`, backend bez portu na hoście, `SERVER_FORWARD_HEADERS_STRATEGY=native`; `DB_USER`/`DB_PASSWORD` wymagane z `.env`.
  4. `.env.example`, `bootRun` czyta `DB_USER`/`DB_PASSWORD` z `.env`, README §10, skill `docker-stack`.
- **Pliki:** `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf`, `*/.dockerignore`, `docker-compose.yml`, `.env.example`, `backend/build.gradle`, `README.md`, `CLAUDE.md`, `.claude/skills/docker-stack/SKILL.md`.
- **Definition of Done:**
  - [x] `docker compose up -d --build` uruchamia trzy serwisy w stanie `healthy`, aplikacja działa pod `http://localhost:8088`
  - [x] Bez `DB_USER`/`DB_PASSWORD` compose odmawia startu; w obrazach nie ma sekretów
  - [x] Przez nginx: UI, `POST /api/urls` → `201`, `GET /{code}` → `302`, NFR-3 → `400`
  - [x] Rate limiting liczy per IP klienta za nginx; podrobiony `X-Forwarded-For` nie omija limitu
  - [x] `bootRun` łączy się z bazą danymi z `.env`; `./gradlew build` zielony
- **Testy:** ręczne według skilla `docker-stack` (sekcja „Weryfikacja”); CI nie buduje obrazów (luka #23 w `docs/architecture.md`).
- **Zależności:** T-02, T-21
- **Do nauki:** multi-stage build; reverse proxy i nagłówki `X-Forwarded-*`; sekrety w zmiennych środowiskowych zamiast w obrazie i repo.

---

## 3. Kolejność i zależności

```mermaid
flowchart LR
    subgraph M0[M0 Fundamenty]
      T01[T-01 repo-setup] --> T02[T-02 docker-compose]
      T02 --> T03[T-03 backend-skeleton]
      T01 --> T04[T-04 frontend-skeleton]
      T03 --> T05[T-05 CI]
      T04 --> T05
    end
    subgraph M1[M1 MVP backend]
      T06[T-06 schemat + repo]
      T07[T-07 generator kodów]
      T08[T-08 walidacja URL]
      T09[T-09 POST /api/urls]
      T10[T-10 GET /code]
      T11[T-11 GET /api/urls/code + CORS]
      T06 --> T09
      T07 --> T08 --> T09
      T09 --> T10 --> T11
    end
    subgraph M2[M2 MVP frontend]
      T12[T-12 klient API] --> T13[T-13 formularz] --> T14[T-14 wynik + kopiuj + statystyki]
    end
    subgraph M3[M3 Jakość]
      T15[T-15 JaCoCo]
      T16[T-16 logowanie]
      T17[T-17 domknięcie MVP]
    end
    subgraph M4[M4+ Po MVP]
      T18[T-18 alias]
      T19[T-19 wygasanie]
      T20[T-20 lista ostatnich]
      T21[T-21 rate limiting]
    end
    T03 --> T06
    T03 --> T07
    T05 --> T06
    T04 --> T12
    T11 --> T12
    T11 --> T15
    T11 --> T16
    T14 --> T17
    T15 --> T17
    T16 --> T17
    T17 --> T18
    T17 --> T19
    T17 --> T20
    T17 --> T21
```

Wskazówka: T-06 i T-07 można robić równolegle; T-12 można zacząć wcześniej na mockach, jeśli kontrakt API (README §5) się nie zmienia. Zadania M4+ są od siebie niezależne – kolejność dowolna (rekomendacja: T-20 → T-18 → T-19 → T-21, od najprostszego).

## 4. Ryzyka

| Ryzyko | Prawdopodobieństwo | Wpływ | Jak ograniczyć |
|--------|--------------------|-------|----------------|
| Spring Boot 4 jest nowy: zmienione nazwy starterów/artefaktów (np. Testcontainers), poradniki w sieci dotyczą Boot 3 | Wysokie | Średni | Generować projekt na start.spring.io, korzystać z oficjalnej dokumentacji i release notes Boot 4; przy błędach kompilacji najpierw sprawdzić nazwy artefaktów. |
| Zmiany w Jacksonie w Boot 4 (nowa główna wersja – inne pakiety/konfiguracja) | Średnie | Średni | Nie kopiować na ślepo konfiguracji `ObjectMapper` z poradników Boot 3; sprawdzić w dokumentacji Boot 4, jak konfiguruje się serializację dat. |
| Docker niedostępny lub wolny lokalnie (Windows) → Testcontainers nie startuje | Średnie | Wysoki | Docker Desktop z WSL2; współdzielony kontener w testach; w razie problemów testy integracyjne i tak przechodzą w CI. |
| Edycja wdrożonego changesetu Liquibase → błąd checksum | Średnie | Średni | Zasada „zawsze nowy changeset” w `CLAUDE.md`; lokalnie w razie potrzeby `docker compose down -v` (czyści dane). |
| Zbyt duże PR-y, trudne do przeglądu | Średnie | Średni | Trzymać się podziału na zadania; jeśli zadanie rośnie > 2 dni – podzielić. |
| Konflikt routingu `/{code}` z innymi ścieżkami | Niskie | Średni | Regex w mapowaniu + test routingu (`/favicon.ico`, `/actuator/health`). |
| Wyścig przy inkrementacji licznika / kolizji kodu | Niskie | Średni | Atomowy `UPDATE`, constraint `UNIQUE` + retry, testy współbieżności. |
| Niepewność wymagań (luki z `architecture.md` §3) blokuje pracę | Średnie | Niski | Przyjąć rekomendacje, zapisać je w README w T-01, zmieniać świadomie później. |
| Niestabilne (flaky) testy frontendu z timerami („Skopiowano!”) | Średnie | Niski | `vi.useFakeTimers()`, `findBy*`/`waitFor` zamiast sztywnych opóźnień. |

## 5. Wskazówki do nauki (zbiorczo)

- **Spring:** warstwy i wstrzykiwanie zależności przez konstruktor; `@Transactional` (propagacja, rollback-only); `@ConfigurationProperties`; `ProblemDetail`.
- **JPA/SQL:** różnica między `save` a `saveAndFlush`; „lost update” i atomowe `UPDATE`; indeksy unikalne w PostgreSQL.
- **Liquibase:** `changeSet`, checksumy, `rollback`; `include` vs `includeAll`.
- **Testy:** piramida testów; `@WebMvcTest` vs `@SpringBootTest`; Testcontainers z `@ServiceConnection`; testy parametryzowane JUnit 5.
- **Frontend:** formularze kontrolowane; React Testing Library – testowanie zachowania, nie implementacji; ARIA (`aria-live`, `aria-invalid`).
- **Bezpieczeństwo:** open redirect; CORS i preflight; token bucket.

---

_Wygenerowane przez agenta architect, 2026-12-01._
