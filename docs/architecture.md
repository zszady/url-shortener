# Architektura – URL Shortener

> Dokument opisuje proponowaną architekturę na podstawie `README.md` (główny dokument wymagań). Gdy wymagania się zmienią, najpierw aktualizujemy README, potem ten plik.

## 1. Podsumowanie

URL Shortener to aplikacja full-stack: jednostronicowy frontend (React + TypeScript + Vite) pozwala wkleić długi adres i dostać krótki link, a backend (Java 21, Spring Boot 4.x, Web MVC + Data JPA) generuje 7-znakowy kod base62, zapisuje go w PostgreSQL 16 i obsługuje przekierowanie `GET /{code}` → `302 Found`. Każde przekierowanie atomowo zwiększa licznik kliknięć, a `GET /api/urls/{code}` zwraca statystyki linku. Schemat bazy tworzy wyłącznie Liquibase (YAML), Hibernate tylko go waliduje. Całość jest celowo prosta: jeden backend (monolit warstwowy), jedna tabela, bez cache i kolejek – to projekt edukacyjny, w którym liczą się dobre nawyki (testy, migracje, CI), a nie skala.

**Stan repozytorium (2026-12-03):** zrealizowane wszystkie zadania z `docs/plan.md` (T-01…T-23): MVP (M0–M3) oraz rozszerzenia FR-4 (T-18), FR-5 (T-19), FR-6 (T-20), NFR-4 (T-21), odświeżenie UI (T-22) i zwijane opcje formularza (T-23). Backend, frontend, `docker-compose.yml` i CI są na `main`. Po PR #33 `docker compose up -d --build` uruchamia pełny lokalny stack (postgres + backend + frontend na nginx) pod `http://localhost:8088`; tryb dev (baza w Dockerze, `bootRun` + `npm run dev`) działa dalej (§11).

## 2. Analiza wymagań

### Wymagania funkcjonalne

| ID | Wymaganie (skrót) | MVP? | Uwagi |
|----|-------------------|------|-------|
| FR-1 | Skrócenie URL: walidacja (http/https, ≤ 2048 znaków), kod 7 znaków base62, do 5 prób przy kolizji, odpowiedź z `code` i `shortUrl` | Tak | Walidacja po obu stronach (FE dla UX, BE jako źródło prawdy). Patrz luki #4, #5, #6. |
| FR-2 | `GET /{code}` → `302` + `Location`; brak kodu → `404`; licznik +1 | Tak | Licznik atomowo w SQL. Patrz luki #9 (HEAD), #10 (cache 302). |
| FR-3 | `GET /api/urls/{code}` – szczegóły i liczba kliknięć | Tak | Zwraca też `expiresAt` (`null` albo data wygaśnięcia, FR-5); dla wygasłego linku nadal `200`. |
| FR-4 | Własny alias 3–30 znaków `[a-zA-Z0-9-_]`, `409` gdy zajęty, słowa zarezerwowane (`app.alias.reserved`), alias rozróżnia wielkość liter | Nie (po MVP) | **Wdrożone w T-18.** Kolumna `code VARCHAR(30)` wystarczyła – brak migracji. Luka #13 rozstrzygnięta. Szczegóły: §5 „Własny alias (FR-4)”. |
| FR-5 | Data wygaśnięcia, wygasły link → `410 Gone` | Nie (po MVP) | **Wdrożone w T-19.** Kolumna `expires_at` z changesetu 001 – brak migracji. Wygasły od chwili `expiresAt` włącznie, sprawdzane na wstrzykniętym `Clock` w `getOriginalUrl` (GET i HEAD) przed atomowym `UPDATE`. Luka #14 rozstrzygnięta. |
| FR-6 | Lista ostatnich linków w localStorage | Nie (po MVP) | **Wdrożone w T-20.** Wyłącznie frontend (hook `useRecentLinks`). |
| MVP-4 | „Podgląd podstawowych informacji o linku” | Tak | Niejasne, czy tylko w API, czy też w UI – patrz luka #3. |

### Wymagania niefunkcjonalne

| ID | Wymaganie (skrót) | MVP? | Uwagi |
|----|-------------------|------|-------|
| NFR-1 | Przekierowanie < 50 ms p95 lokalnie | Tak (pomiar w M3) | Indeks na `code` + jeden `SELECT` + jeden `UPDATE` z łatwością to spełnia. Brakuje metody pomiaru – luka #16. |
| NFR-2 | Tylko schematy `http`/`https` | Tak | Walidacja przez parsowanie `java.net.URI`, nie tylko `startsWith`. |
| NFR-3 | Brak przekierowań na domenę skracacza | Tak | Porównanie hosta (i portu) z `APP_BASE_URL` – luka #7. |
| NFR-4 | Rate limiting 30/min/IP | Nie (po MVP) | **Wdrożone w T-21.** Własny licznik w pamięci (okno stałe) w interceptorze MVC, tylko `POST /api/urls`; przekroczenie → `429` + `Retry-After`. Szczegóły: §5 „Rate limiting (NFR-4)”, §9. |
| NFR-5 | CORS w dev tylko dla originu frontendu | Tak | Przy proxy Vite (dev) i nginx (Docker) żądania są same-origin, CORS nie jest potrzebny – luka #11. |
| NFR-6 | Konfiguracja DB i base URL ze zmiennych środowiskowych | Tak | `application.yml` z placeholderami `${DB_URL:...}`; dane logowania do bazy z `.env` (gitignored) dla compose i `bootRun` – §5 „Konfiguracja”. |
| NFR-7 | Strukturalne logi (tworzenie linków, błędy) | Tak | Wbudowane structured logging w Spring Boot – luka #12. |
| NFR-8 | `GET /actuator/health` | Tak | Wystawić tylko `health` (i ew. `info`). |
| NFR-9 | Warstwy controller → service → repository, DTO ≠ encje | Tak | Rekordy Javy jako DTO. |
| NFR-10 | Pokrycie logiki serwisu ≥ 80% | Tak | Wymaga JaCoCo, którego nie ma w stacku – luka #15. |

## 3. Luki i pytania otwarte

| # | Problem | Wpływ | Rekomendacja |
|---|---------|-------|--------------|
| 1 | Spis treści: pozycja „13. Poza zakresem” linkuje do `#14-poza-zakresem`, a sekcja ma numer 13. | Niski (zepsuty link). | Poprawić kotwicę na `#13-poza-zakresem`. |
| 2 | Sekcja „Kluczowe zależności backendu” zapowiada „poniższą listę”, ale listy nie ma. | Średni – niepewność, które startery wybrać. | Na start.spring.io wybrać: Spring Web (MVC), Spring Data JPA, Validation, Actuator, Liquibase Migration, PostgreSQL Driver, Testcontainers (+ Docker Compose Support opcjonalnie). Po wygenerowaniu wkleić faktyczną listę z `build.gradle` do README. |
| 3 | MVP pkt 4 („podgląd informacji o linku”) – nie wiadomo, czy UI ma pokazywać statystyki, czy wystarczy API (FR-3). Sekcja 7 (Frontend) o statystykach milczy. | Średni – zakres M2. | W MVP: po utworzeniu linku karta wyniku pokazuje oryginalny URL, datę utworzenia i liczbę kliknięć z przyciskiem „Odśwież” (woła `GET /api/urls/{code}`). Bez routera i osobnej podstrony. |
| 4 | Walidacja URL opisana jako „musi zaczynać się od `http://` lub `https://`” – to przepuści np. `http://` bez hosta, spacje, `http://exa mple.com`. | Wysoki – śmieci w bazie, potencjalne błędy przy `Location`. | Własny walidator: `trim()`, długość 1–2048, parsowanie `new URI(...)`, schemat `http`/`https` (bez względu na wielkość liter), niepusty host. Błąd → `400` z komunikatem po angielsku. |
| 5 | Brak kodu błędu, gdy 5 prób generowania kodu się nie powiedzie. | Niski (praktycznie nie wystąpi: 62⁷ ≈ 3,5 × 10¹² kombinacji), ale musi być obsłużone. | Rzucić `CodeGenerationException` → `503 Service Unavailable` w formacie ProblemDetail + log `ERROR`. |
| 6 | Nieopisane: czy ten sam URL skracany dwa razy daje ten sam kod? | Średni – wpływa na logikę serwisu i testy. | Za każdym razem **nowy** kod (prościej, niezależne statystyki, brak wycieku informacji „ktoś już to skrócił”). |
| 7 | NFR-3: nie zdefiniowano, co znaczy „własna domena” (host? host+port? `localhost` vs `127.0.0.1`?). | Średni – możliwe pętle przekierowań. | Odrzucać (`400`), gdy host URL-a (bez względu na wielkość liter) jest równy hostowi z `APP_BASE_URL`; dla hostów lokalnych dodatkowo porównać port. Lista dodatkowych hostów do zablokowania jako opcjonalna właściwość `app.blocked-hosts`. |
| 8 | Brak opisanych odpowiedzi błędów poza 400/404/409/410: zły JSON, brak pola `url`, `405`, `500`. | Średni – niespójne odpowiedzi. | Wszystko przez `@RestControllerAdvice` + `ProblemDetail`; zły/pusty JSON → `400`; nieobsłużony wyjątek → `500` z ogólnym `detail` (bez stack trace). Włączyć `spring.mvc.problemdetails.enabled=true`. |
| 9 | Spring MVC domyślnie obsługuje `HEAD` dla mapowań `GET` – `HEAD /{code}` też zwiększyłby licznik (podglądy linków, crawlery). | Niski – zawyżone statystyki. | Zliczać tylko metodę `GET` (sprawdzić `request.getMethod()` lub osobne mapowanie dla `HEAD` bez inkrementacji). Do opisania w README. |
| 10 | Przeglądarka może zbuforować odpowiedź przekierowania i ominąć licznik. | Niski. | Przy `302` ustawić `Cache-Control: no-store` (lub `private, max-age=0`). |
| 11 | NFR-5 vs sekcja 7: przy proxy Vite (`/api` → `:8080`) żądania są same-origin, więc CORS w dev nie jest potrzebny. | Niski – zamieszanie. | Mimo to skonfigurować CORS dla `/api/**` z originem z właściwości `app.cors.allowed-origins` (domyślnie `http://localhost:5173`) – przyda się przy wywołaniach bez proxy. Nie używać `*`. |
| 12 | NFR-7 nie określa formatu logów ani tego, czy logować pełne URL-e. | Niski. | Użyć wbudowanego structured loggingu Spring Boot (`logging.structured.format.console`, np. `ecs` lub `logstash` – sprawdzić dostępne wartości w dokumentacji Boot 4) w profilu `prod` (`SPRING_PROFILES_ACTIVE=prod`, format `logstash`), czytelny format domyślnie (bez profilu). Logować `code`, host docelowy i długość URL-a, nie pełny URL z parametrami (mogą zawierać tokeny). |
| 13 | ~~FR-4: nie wiadomo, czy alias jest case-sensitive i czy słowa zarezerwowane porównujemy bez względu na wielkość liter. Lista nie obejmuje np. `favicon.ico`, `index.html`, `health`.~~ | – | **Rozstrzygnięte (T-18, README FR-4):** unikalność aliasu rozróżnia wielkość liter (`MyLink` ≠ `mylink`, jak kody base62); słowa zarezerwowane porównujemy bez rozróżniania wielkości liter; lista w `app.alias.reserved` (`api`, `admin`, `actuator`, `assets`, `error`, `health`, `static`, `index`, `favicon`, `robots`). Nazwy z kropką (`favicon.ico`, `index.html`) i tak odpada wzorzec aliasu. |
| 14 | FR-5: brak reguł dla `expiresAt` w przeszłości przy tworzeniu i dla `GET /api/urls/{code}` wygasłego linku. | Niski (po MVP). | `expiresAt` musi być w przyszłości (`@Future` → `400`); `GET /api/urls/{code}` dla wygasłego linku nadal zwraca `200` (statystyki są przydatne), tylko przekierowanie zwraca `410`. |
| 15 | NFR-10 (≥ 80% pokrycia) bez narzędzia do pomiaru. | Średni – wymaganie nieweryfikowalne. | Dodać plugin `jacoco` w Gradle z `jacocoTestCoverageVerification` ograniczonym do pakietu `service` i podpiąć pod `check`. |
| 16 | NFR-1 bez metody pomiaru. | Niski. | Jednorazowy pomiar w M3: metryka `http.server.requests` z Actuatora lub proste narzędzie obciążeniowe (np. `hey`, k6) – wynik zapisać w `docs/`. |
| 17 | Niespójność schematu: tabela w README mówi `BIGSERIAL`, przykład changesetu używa `BIGINT` + `autoIncrement`. Unikalny indeks na `code` jest wymieniony osobno, choć `unique: true` już go tworzy. | Niski. | Zostać przy changesecie (`BIGINT autoIncrement` → w PostgreSQL kolumna identity) i encji z `GenerationType.IDENTITY`. Nie tworzyć drugiego indeksu – constraint `UNIQUE` wystarczy; nadać mu nazwę (`uq_short_url_code`). |
| 18 | `includeAll` w changelogu głównym: kolejność zależy od sortowania nazw plików, a dokumentacja Liquibase odradza `includeAll` przy dłuższym życiu projektu. | Niski. | Zostać przy `includeAll` (jak w README) z prefiksami `001-`, `002-`… **albo** jawnie `include` każdy plik. Rekomendacja: jawne `include` – czytelniej dla początkującego. Decyzję wpisać do README. |
| 19 | ~~Brak informacji, jak frontend jest serwowany poza trybem dev (docker / build produkcyjny).~~ | – | **Rozstrzygnięte (PR #33, README §10 „Całość w Dockerze”):** pełny lokalny stack w `docker-compose.yml` – `postgres` + `backend` + `frontend` (nginx z `dist/`). nginx to jedyne wejście (`127.0.0.1:8088`): serwuje frontend i przekazuje `/api/` oraz krótkie linki (i `/actuator/health`) do backendu, który nie jest publikowany na hoście. Nagłówki proxy: `Host $http_host` (zachowuje port widziany przez przeglądarkę) i **nadpisywany** `X-Forwarded-For $remote_addr`; backend ma `SERVER_FORWARD_HEADERS_STRATEGY=native`, więc rate limiting (NFR-4) liczy per IP klienta, a nie per IP nginx. Tryb dev (Vite + proxy) bez zmian. Wdrożenie produkcyjne nadal poza zakresem (README §13). |
| 20 | Nie podano pakietu bazowego Javy ani `group` w Gradle (`.../urlshortener/`). | Niski. | Przyjęto `pl.zsz.urlshortener` (`group = pl.zsz`). Wpisać do README/CLAUDE.md. |
| 21 | Brak `.gitignore` i `CLAUDE.md` w repo; katalog `.idea/` jest nieśledzony i łatwo go przypadkiem zacommitować. | Średni – śmieci w repo. | W pierwszym zadaniu dodać `.gitignore` (`.idea/`, `build/`, `.gradle/`, `node_modules/`, `dist/`, `.env`) i `CLAUDE.md`. |
| 22 | Format dat nie jest jawnie opisany (przykłady pokazują ISO-8601 w UTC z `Z`). | Niski. | W DTO używać `Instant` – Jackson serializuje go jako ISO-8601 UTC; wyłączyć zapis dat jako timestampów, jeśli domyślnie włączony. |
| 23 | CI (`ci.yml`) nie buduje obrazów Docker – zepsuty `Dockerfile` lub `nginx.conf` (np. nowa zależność, zmiana wersji Node) wyjdzie dopiero przy lokalnym `docker compose up --build`. | Niski–średni (stack Docker to tylko lokalne uruchomienie). | Opcjonalnie trzeci job CI: `docker compose build` (bez uruchamiania, z cache BuildKit). Do tego czasu przy zmianach w `Dockerfile`/`nginx.conf`/`.nvmrc` ręczna weryfikacja z `.claude/skills/docker-stack/SKILL.md`. |

## 4. Widok systemu

Są dwa tryby uruchomienia (README §10). Backend, baza i kod frontendu są w obu te same – różni się tylko to, kto serwuje frontend i pod jakim adresem działają krótkie linki.

**Tryb deweloperski** (baza w Dockerze, backend i frontend lokalnie, hot reload):

```mermaid
flowchart LR
    U[Przeglądarka użytkownika]
    subgraph FE[Frontend]
      V["Vite dev server :5173<br/>React + TS"]
    end
    subgraph BE["Backend :8080 - Spring Boot (bootRun)"]
      API["/api/** - REST JSON"]
      R["GET /{code} - przekierowanie"]
      ACT["/actuator/health"]
    end
    DB[("PostgreSQL 16 (Docker, 127.0.0.1:5432)<br/>tabela short_url<br/>schemat: Liquibase")]

    U -- "UI: http://localhost:5173" --> V
    V -- "proxy /api/*" --> API
    U -- "krótki link http://localhost:8080/aB3xY9k" --> R
    API --> DB
    R --> DB
    R -- "302 Location" --> U
```

W dev krótkie linki wskazują **bezpośrednio na backend** (`APP_BASE_URL=http://localhost:8080`), więc przekierowanie nie przechodzi przez frontend. Frontend rozmawia z backendem tylko przez `/api`.

**Całość w Dockerze** (`docker compose up -d --build`, jeden adres `http://localhost:8088`):

```mermaid
flowchart LR
    U[Przeglądarka użytkownika]
    subgraph DC["docker compose (sieć url-shortener_default)"]
      N["frontend: nginx :80<br/>host: 127.0.0.1:8088<br/>pliki z dist/"]
      subgraph BE["backend :8080 - Spring Boot (niepublikowany)"]
        API["/api/** - REST JSON"]
        R["GET /{code} - przekierowanie"]
        ACT["/actuator/health"]
      end
      DB[("postgres :5432<br/>wolumen postgres-data")]
    end

    U -- "http://localhost:8088 (UI, /api, krótkie linki)" --> N
    N -- "/, /assets/*, pliki z public/" --> U
    N -- "proxy /api/*" --> API
    N -- "proxy pozostałych ścieżek" --> R
    N -- "proxy" --> ACT
    API --> DB
    R --> DB
    R -- "302 Location (przez nginx)" --> U
```

W Dockerze nginx jest **jedynym wejściem**: UI, API i krótkie linki są pod jednym originem (`APP_BASE_URL=http://localhost:8088`), więc frontend woła względne `/api` tak samo jak w dev i nie potrzebuje CORS. Backend nie ma portu na hoście – dzięki temu nikt nie ominie nginx, który ustawia `X-Forwarded-For` (rate limiting, §5). Szczegóły: §11.

## 5. Backend

### Pakiety i odpowiedzialności

Pakiet bazowy: `pl.zsz.urlshortener` (luka #20).

| Pakiet | Odpowiedzialność | Kluczowe klasy |
|--------|------------------|----------------|
| `controller` | Mapowanie HTTP ↔ DTO, kody odpowiedzi; zero logiki biznesowej. | `ShortUrlApiController` – `POST /api/urls` (URL + opcjonalny alias), `GET /api/urls/{code}`.<br/>`RedirectController` – `GET /{code}` → `302`. |
| `service` | Logika biznesowa: walidacja domenowa, generowanie kodu, kolizje, inkrementacja licznika. | `ShortUrlService` – tworzenie (`create(url, alias)`: losowy kod albo alias FR-4), odczyt, rozwiązywanie kodu przy przekierowaniu.<br/>`CodeGenerator` – losuje 7-znakowy kod base62 z `SecureRandom` (interfejs + implementacja, by w testach podstawić deterministyczną wersję).<br/>`UrlValidator` (lub `ShortUrlPolicy`) – reguły NFR-2/NFR-3. |
| `repository` | Dostęp do bazy przez Spring Data JPA. | `ShortUrlRepository extends JpaRepository<ShortUrl, Long>` – `findByCode`, `existsByCode`, `incrementClickCount(code)` (`@Modifying @Query`). |
| `model` | Encje JPA. | `ShortUrl` – mapowanie tabeli `short_url`. |
| `dto` | Kontrakty API jako rekordy Javy. | `CreateShortUrlRequest(String url, String alias)` z adnotacjami walidacji (`alias` opcjonalny, `@Pattern`); `ShortUrlResponse`, `ShortUrlDetailsResponse`. |
| `exception` | Wyjątki domenowe i globalny handler. | `ShortUrlNotFoundException`, `InvalidUrlException`, `CodeGenerationException`, `ReservedAliasException`, `AliasAlreadyExistsException`, `RateLimitExceededException` (NFR-4, niesie `Duration retryAfter`), `GlobalExceptionHandler` (`@RestControllerAdvice`). |
| `config` | Konfiguracja, właściwości i rate limiting. | `AppProperties` (`@ConfigurationProperties(prefix = "app")`, `@Validated` – `baseUrl`, `code.length`, `cors.allowedOrigins`, `alias.reserved`, `rateLimit.requests` (≥ 1, domyślnie 30) i `rateLimit.window` (≥ 1 s, domyślnie `1m`)), `WebConfig` (CORS z `exposedHeaders(Retry-After)`; rejestracja `RateLimitInterceptor` dla `/api/urls`), `ClockConfig` (bean `Clock` – ułatwia testy czasu; używany w FR-5 i NFR-4).<br/>`RateLimiter` – zwykła klasa (nie bean): okno stałe per klucz (IP) w `ConcurrentHashMap`, zliczanie przez atomowe `compute`, sprzątanie zakończonych okien raz na okno, czas z wstrzykniętego `Clock`.<br/>`RateLimitInterceptor` (`HandlerInterceptor`, NFR-4) – dla `POST` pyta `RateLimiter` o `request.getRemoteAddr()` i przy przekroczeniu rzuca `RateLimitExceededException`. |

Mapowanie encja ↔ DTO robimy ręcznie (statyczna metoda `from(...)` w rekordzie lub mały `ShortUrlMapper`) – MapStruct przy kilku polach to zbędna zależność.

### Strategia generowania kodu

**Wybór: losowy kod base62 z `SecureRandom`, 7 znaków, sprawdzenie unikalności, do 5 prób.**

```
alfabet = "ABC...Zabc...z0123456789" (62 znaki)
kod = 7 × alfabet[secureRandom.nextInt(62)]
```

- Przestrzeń: 62⁷ ≈ 3,5 × 10¹². Przy milionie linków prawdopodobieństwo kolizji pojedynczego losowania ≈ 3 × 10⁻⁷, więc limit 5 prób w praktyce nigdy nie zostanie osiągnięty.
- `SecureRandom` zamiast `Random`, bo kody nie powinny być przewidywalne (ktoś mógłby enumerować cudze linki).
- **Obsługa kolizji – dwa poziomy:**
  1. przed zapisem `existsByCode(code)` – tani test, pokrywa 99,99…% przypadków;
  2. siatka bezpieczeństwa: constraint `UNIQUE` w bazie. Gdy dwa żądania wylosują ten sam kod w tym samym momencie, `saveAndFlush` rzuci `DataIntegrityViolationException` – łapiemy go i ponawiamy próbę. Uwaga: pętla ponowień nie może być wewnątrz jednej transakcji, którą wyjątek oznaczył jako rollback-only – najprościej nie oznaczać metody tworzącej `@Transactional` (każdy `saveAndFlush` ma własną transakcję repozytorium).
- Po 5 nieudanych próbach → `CodeGenerationException` → `503`.

| Alternatywa | Zalety | Wady |
|-------------|--------|------|
| **Losowy base62 + retry (wybrane)** | Prosty, nieprzewidywalne kody, zgodny z FR-1 (wymaga obsługi kolizji). | Teoretyczne kolizje, dodatkowe zapytanie `exists`. |
| Sekwencja DB (`id`) + kodowanie base62 | Zero kolizji, jedno źródło prawdy. | Kody przewidywalne i kolejne (enumeracja), krótkie na początku (trzeba paddingu/obfuskacji), kod znany dopiero po `INSERT`. |
| Hash URL-a (np. SHA-256 → base62, obcięty) | Deterministyczny – ten sam URL = ten sam kod. | Kolizje po obcięciu i tak trzeba obsługiwać; sprzeczne z rekomendacją „nowy kod za każdym razem” (luka #6). |
| UUID | Brak kolizji. | Za długi – przeczy idei skracacza. |

### Własny alias (FR-4, wdrożone w T-18)

Gdy żądanie zawiera `alias`, `ShortUrlService.create(url, alias)` nie losuje kodu, tylko zapisuje alias w tej samej kolumnie `code`:

1. `CreateShortUrlRequest` przycina alias, a pusty lub biały zamienia na `null` (= kod losowy). `@Pattern("[a-zA-Z0-9_-]{3,30}")` sprawdza format – ten sam zbiór znaków i długość co trasa `GET /{code}`, więc każdy przyjęty alias da się otworzyć.
2. Polityka URL (NFR-2/NFR-3) jak dla kodu losowego.
3. Słowa zarezerwowane z `app.alias.reserved` porównujemy **bez rozróżniania wielkości liter** (`alias.toLowerCase(Locale.ROOT)`), żeby `API` czy `Admin` nie udawały ścieżek systemowych → `ReservedAliasException` → `400`.
4. `existsByCode(alias)` – unikalność **rozróżnia wielkość liter** (`MyLink` ≠ `mylink`), tak jak kody base62 → zajęty: `AliasAlreadyExistsException` → `409`.
5. `saveAndFlush`. Przy wyścigu dwóch żądań o ten sam alias constraint `UNIQUE` rzuca `DataIntegrityViolationException`. Zamieniamy go na `409` **tylko wtedy, gdy `existsByCode(alias)` potwierdzi**, że wiersz z tym kodem już jest. Inne naruszenie integralności leci dalej i kończy się `500` – nie maskujemy prawdziwego błędu jako „alias zajęty”. W odróżnieniu od kodu losowego nie ma ponowień: użytkownik musi wybrać inny alias.

### Rate limiting (NFR-4, wdrożone w T-21)

Limit dotyczy **tylko** tworzenia linków (`POST /api/urls`) – przekierowania i `GET /api/urls/{code}` nie są limitowane.

1. `WebConfig.addInterceptors` rejestruje `RateLimitInterceptor` dla ścieżki `/api/urls`. Interceptor przepuszcza metody inne niż `POST` (np. preflight CORS `OPTIONS`).
2. Kluczem jest `request.getRemoteAddr()`. Kod aplikacji nigdy nie czyta `X-Forwarded-For` sam, bo ustawia go klient i łatwo go podrobić. Domyślnie (dev, testy) `getRemoteAddr()` to adres połączenia TCP. W stacku Docker backend ma `SERVER_FORWARD_HEADERS_STRATEGY=native`: Tomcat (`RemoteIpValve`) podmienia `getRemoteAddr()` na IP z `X-Forwarded-For`, ale tylko gdy połączenie przyszło od zaufanego proxy (domyślnie adresy prywatne, czyli sieć Dockera). Bezpieczne, bo nginx ten nagłówek **nadpisuje** (`$remote_addr`, nie `$proxy_add_x_forwarded_for`), a backend nie jest publikowany na hoście.
3. `RateLimiter.tryAcquire(ip)` – **okno stałe**: okno klucza zaczyna się przy jego pierwszym żądaniu i resetuje po upływie `window`. Licznik zwiększa `ConcurrentHashMap.compute`, które działa atomowo dla klucza, więc równoległe żądania z jednego IP nie gubią inkrementacji (licznik jest ograniczony do `limit + 1`, nie przepełni się). Zwraca pusty `Optional` albo czas do końca okna.
4. Bez sprzątania mapa trzymałaby każde widziane IP – dlatego raz na okno (`AtomicReference` z terminem + `compareAndSet`, by sprzątał jeden wątek) usuwamy zakończone okna przez `values().removeIf(...)`.
5. Przekroczenie → `RateLimitExceededException(retryAfter)` → `GlobalExceptionHandler` zwraca `429` `ProblemDetail` i `Retry-After` w pełnych sekundach (zaokrąglenie w górę, min. 1 – zaokrąglenie w dół kazałoby klientowi wrócić, gdy nadal jest zablokowany).
6. Interceptor działa przed walidacją w kontrolerze, więc **także niepoprawne żądania (`400`) zużywają limit** – to celowe, bo spam błędnymi danymi też obciąża serwer.

**Dlaczego interceptor, a nie filtr servletowy:** interceptor działa wewnątrz Spring MVC, więc rzucony wyjątek trafia do `@RestControllerAdvice` jak każdy inny błąd i dostaje ten sam format `ProblemDetail`. Filtr działa przed `DispatcherServlet` – musiałby sam składać odpowiedź JSON. **Dlaczego własny licznik, a nie Bucket4j:** kilkadziesiąt linii kodu bez nowej zależności i dobra okazja do nauki współbieżności; przy wielu instancjach i tak trzeba by zmienić podejście (§13).

**Znane ograniczenia (świadome):**
- Za reverse proxy bez `server.forward-headers-strategy` `getRemoteAddr()` zwraca IP proxy i wszyscy klienci dzielą jeden limit. W `docker-compose.yml` jest to już skonfigurowane (luka #19); każde nowe proxy przed backendem wymaga tego samego (zaufane proxy + nadpisywany nagłówek), nigdy ręcznego czytania surowego nagłówka.
- Na Docker Desktop (Windows/macOS) wszystkie żądania z hosta przychodzą do nginx z jednego adresu bramki Dockera, więc lokalnie i tak wszyscy dzielą jeden limit – to oczekiwane.
- Stan jest w pamięci jednej JVM: osobny dla każdej instancji i znika po restarcie.
- Okno stałe przepuszcza do **2× limit** w krótkim czasie na granicy dwóch okien (koniec jednego + początek następnego).
- Klient IPv6 zwykle ma całą pulę /64 i może zmieniać adres, dostając nowy limit.

### Obsługa błędów

- `@RestControllerAdvice` (`GlobalExceptionHandler`), najlepiej rozszerzający `ResponseEntityExceptionHandler`, dzięki czemu błędy frameworka (zły JSON, `405`, brak handlera) też wracają jako `ProblemDetail`.
- Mapowanie:

| Wyjątek | Status | `detail` (przykład) |
|---------|--------|---------------------|
| `MethodArgumentNotValidException`, `InvalidUrlException` | 400 | "The provided URL is invalid" (+ właściwość `errors` z listą pól); gdy wszystkie błędy pól dotyczą `alias`: "The provided alias is invalid"; gdy wszystkie dotyczą `expiresAt`: "The provided expiration date is invalid" |
| `InvalidExpirationException` (FR-5) | 400 | "The provided expiration date is invalid" + `errors[field=expiresAt]` (data ≤ teraz wg `Clock` po przycięciu do µs albo > `9999-12-31T23:59:59Z`) |
| `HttpMessageNotReadableException` | 400 | "Malformed request body" |
| `ShortUrlNotFoundException` | 404 | "Short URL with code 'xyz' not found" |
| `ReservedAliasException` (FR-4) | 400 | "This alias is reserved" + `errors: [{"field": "alias", "message": ...}]` (ten sam kształt co błędy Bean Validation) |
| `AliasAlreadyExistsException` (FR-4) | 409 | "Alias is already taken" (także wyścig na `UNIQUE` potwierdzony przez `existsByCode`) |
| `ShortUrlExpiredException` (FR-5) | 410 | "Short URL has expired" |
| `RateLimitExceededException` (NFR-4) | 429 | "Too many requests, please try again later" + nagłówek `Retry-After` (sekundy do końca okna, zaokrąglone w górę, min. 1) |
| `CodeGenerationException` | 503 | "Could not generate a unique code, please try again" |
| inne `Exception` | 500 | "An unexpected error occurred" (szczegóły tylko w logu) |

- Dla `GET /{code}` zwracamy ten sam `ProblemDetail` w JSON (przeglądarka pokaże surowy JSON). Ładna strona 404 to ewentualne rozszerzenie.

### Walidacja

- Bean Validation na DTO: `@NotBlank`, `@Size(max = 2048)` na polu `url`.
- Własna adnotacja `@ValidUrl` + `ValidUrlValidator implements ConstraintValidator` – parsuje `URI`, sprawdza schemat `http`/`https` i niepusty host (NFR-2).
- Reguła NFR-3 (host ≠ host `APP_BASE_URL`) zależy od konfiguracji, więc trzymamy ją w serwisie (`UrlPolicy`) i rzucamy `InvalidUrlException` → `400`. Dzięki temu walidator adnotacji nie potrzebuje wstrzykiwania właściwości.
- Przed walidacją: `trim()` wejścia w kompaktowym konstruktorze `CreateShortUrlRequest`, żeby `@Size`, `@ValidUrl`, polityka i zapis do bazy widziały tę samą wartość. Tak samo `alias` – po przycięciu pusty staje się `null`.
- Alias: format sprawdza Bean Validation (`@Pattern`), a słowa zarezerwowane – serwis, bo lista pochodzi z konfiguracji (ta sama zasada co przy NFR-3).
- `UrlPolicy` normalizuje host przed porównaniem: małe litery, bez końcowej kropki (`sho.rt.` = `sho.rt`). Dla hostów lokalnych (`localhost`, `127.0.0.1`, `[::1]` jako jeden zbiór) porównuje też efektywny port (R-2); inne adresy 127.x i `0.0.0.0` świadomie pomijamy.
- Domeny IDN backend przyjmuje tylko jako punycode (`xn--...`): `java.net.URI` nie zwraca hosta dla znaków spoza ASCII ani dla `_`. Frontend wysyła `new URL(x).href`, które samo zamienia IDN na punycode.

### Atomowy licznik kliknięć

```java
@Modifying
@Query("update ShortUrl s set s.clickCount = s.clickCount + 1 where s.code = :code")
int incrementClickCount(@Param("code") String code);
```

- Jedno zapytanie `UPDATE` – baza sama blokuje wiersz, więc równoległe kliknięcia się nie gubią (w przeciwieństwie do „odczytaj → +1 → zapisz” w Javie).
- Metoda serwisu `resolveForRedirect(code)` jest `@Transactional`: pobiera `originalUrl` (`findByCode`), sprawdza istnienie i wygaśnięcie (FR-5, T-19), wywołuje `incrementClickCount`. Wynik `0` zaktualizowanych wierszy → `404`.
- Zliczamy tylko `GET`, nie `HEAD` (luka #9); odpowiedź `302` z `Cache-Control: no-store` (luka #10).

### Konfiguracja (NFR-6)

`application.yml` (szkic):

```yaml
spring:
  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:5432/urlshortener}
    username: ${DB_USER:postgres}
    password: ${DB_PASSWORD:postgres}
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
  liquibase:
    change-log: classpath:db/changelog/db.changelog-master.yaml
  mvc:
    problemdetails:
      enabled: true
app:
  base-url: ${APP_BASE_URL:http://localhost:8080}
  code:
    length: 7
  cors:
    allowed-origins: ${APP_CORS_ALLOWED_ORIGINS:http://localhost:5173}
  alias:
    reserved: [api, admin, actuator, assets, error, health, static, index, favicon, robots]  # FR-4, case-insensitive
  rate-limit:  # NFR-4: maks. POST /api/urls z jednego IP w jednym oknie
    requests: ${APP_RATE_LIMIT_REQUESTS:30}
    window: ${APP_RATE_LIMIT_WINDOW:1m}   # format Duration: 30s, 1m, 1h
management:
  endpoints:
    web:
      exposure:
        include: health
```

- `open-in-view: false` – świadomie wyłączamy wzorzec, który ukrywa problemy z transakcjami.
- `AppProperties` jest `@Validated`, więc błędna wartość `app.*` (np. `code.length` spoza 3–30) zatrzymuje start aplikacji zamiast psuć działanie później. `app.alias.reserved` nie ma zmiennej środowiskowej – to reguła produktu, a nie ustawienie środowiska. Limit NFR-4 ma zmienne (`APP_RATE_LIMIT_REQUESTS`, `APP_RATE_LIMIT_WINDOW`), bo jego właściwa wartość zależy od wdrożenia.
- Domyślne `postgres`/`postgres` w `application.yml` to tylko awaryjna wartość dla `bootRun` bez `.env`; w CI/Testcontainers dane przychodzą z kontenera (`@ServiceConnection`).
- **Sekrety i `.env`:** jedynym źródłem `DB_USER` i `DB_PASSWORD` jest plik `.env` w katalogu głównym (w `.gitignore`; w repo jest tylko szablon `.env.example` z pustymi wartościami). `docker compose` czyta cały plik i wymaga obu zmiennych bez wartości domyślnej (`${DB_PASSWORD:?...}`). `./gradlew bootRun` czyta z `../.env` **tylko te dwa klucze** (`tasks.named('bootRun')` w `backend/build.gradle`), żeby wartości dockerowe (np. `APP_BASE_URL` z portem 8088) nie zepsuły trybu dev; zmienna już ustawiona w środowisku (terminal, Run Configuration w IntelliJ) ma pierwszeństwo, a testy `.env` nie czytają. Obrazy Docker nie zawierają sekretów – `.dockerignore` wyklucza `.env*`, a wartości trafiają do kontenera jako zmienne środowiskowe w chwili startu.
- Dokładne nazwy kluczy (szczególnie Liquibase i Actuator w Boot 4) zweryfikuj w dokumentacji Spring Boot 4 / w projekcie z start.spring.io.

### Routing: `GET /{code}` vs `/api/**` i `/actuator/**`

- Spring MVC wybiera **najbardziej szczegółowe** dopasowanie, więc `/api/urls` i `/actuator/health` wygrywają z `/{code}` – nie ma konfliktu, bo `/{code}` dopasowuje tylko **jeden** segment ścieżki (`/api/urls` ma dwa).
- Problem stanowią jednosegmentowe ścieżki: `/api`, `/actuator`, `/favicon.ico`, `/robots.txt`. Zawęzić wzorzec regexem: `@GetMapping("/{code:[a-zA-Z0-9_-]{3,30}}")` – pasuje do kodów i aliasów (ten sam wzorzec co `@Pattern` aliasu), a nie łapie ścieżek z kropką. `/api` i `/actuator` (gołe) i tak skończą się `404`, co jest poprawne, a FR-4 zabrania takich aliasów (`app.alias.reserved`). Na liście jest też `error`, bo ścieżka błędów Spring Boot `/error` wygrywa z `/{code}` – alias `error` byłby nieosiągalny.
- `RedirectController` zwraca `ResponseEntity.status(HttpStatus.FOUND).location(URI.create(originalUrl)).header(CACHE_CONTROL, "no-store").build()`.

## 6. Diagramy sekwencji

### Tworzenie linku

```mermaid
sequenceDiagram
    actor U as Użytkownik
    participant FE as Frontend (React)
    participant C as ShortUrlApiController
    participant S as ShortUrlService
    participant G as CodeGenerator
    participant R as ShortUrlRepository
    participant DB as PostgreSQL

    U->>FE: wkleja URL, Enter / "Skróć"
    FE->>FE: walidacja klienta (puste? format?)
    FE->>C: POST /api/urls {url, alias?}
    Note over FE,C: RateLimitInterceptor (NFR-4) przed kontrolerem: limit IP przekroczony → 429 ProblemDetail + Retry-After
    C->>C: Bean Validation (@NotBlank, @Size, @ValidUrl, @Pattern aliasu)
    alt niepoprawne dane
        C-->>FE: 400 ProblemDetail
    else poprawne
        C->>S: create(url, alias)
        S->>S: polityka NFR-3 (host ≠ APP_BASE_URL)
        opt alias podany (FR-4)
            S->>S: alias na liście app.alias.reserved? (bez wielkości liter)
            S->>R: existsByCode(alias) (z wielkością liter)
            S->>R: saveAndFlush(ShortUrl)
            Note over S,DB: zarezerwowany → 400; zajęty lub DataIntegrityViolation potwierdzony przez existsByCode → 409; bez ponowień
        end
        loop alias pusty: maks. 5 prób
            S->>G: generate()
            G-->>S: kod 7 znaków
            S->>R: existsByCode(kod)
            R->>DB: SELECT
            alt kod wolny
                S->>R: saveAndFlush(ShortUrl)
                R->>DB: INSERT
                Note over S,DB: DataIntegrityViolation (wyścig) → kolejna próba
            end
        end
        alt 5 porażek
            S-->>C: CodeGenerationException
            C-->>FE: 503 ProblemDetail
        else zapisano
            S-->>C: ShortUrl
            C-->>FE: 201 {code, shortUrl, originalUrl, createdAt}
            FE-->>U: krótki link + "Kopiuj"
        end
    end
```

### Przekierowanie

```mermaid
sequenceDiagram
    actor U as Przeglądarka
    participant C as RedirectController
    participant S as ShortUrlService
    participant R as ShortUrlRepository
    participant DB as PostgreSQL

    U->>C: GET /aB3xY9k
    C->>S: resolveForRedirect("aB3xY9k")
    S->>R: findByCode
    R->>DB: SELECT ... WHERE code = ? (indeks unikalny)
    alt brak
        S-->>C: ShortUrlNotFoundException
        C-->>U: 404 ProblemDetail
    else wygasł (FR-5, T-19)
        S-->>C: ShortUrlExpiredException
        C-->>U: 410 ProblemDetail
    else istnieje
        S->>R: incrementClickCount(code)
        R->>DB: UPDATE short_url SET click_count = click_count + 1 WHERE code = ?
        S-->>C: originalUrl
        C-->>U: 302 Location: originalUrl, Cache-Control: no-store
        U->>U: przeglądarka otwiera originalUrl
    end
```

## 7. Baza danych

Tabela `short_url` (zgodnie z README):

| Kolumna | Typ | Ograniczenia |
|---------|-----|--------------|
| `id` | `BIGINT` identity (auto-increment) | PK `pk_short_url` |
| `code` | `VARCHAR(30)` | `NOT NULL`, `UNIQUE` (`uq_short_url_code`) |
| `original_url` | `VARCHAR(2048)` | `NOT NULL` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, default `now()` |
| `expires_at` | `TIMESTAMPTZ` | `NULL` (używane od FR-5) |
| `click_count` | `BIGINT` | `NOT NULL`, default `0` |

Indeksy:
- `uq_short_url_code` – tworzony przez constraint `UNIQUE`; obsługuje `findByCode` i `incrementClickCount`. Osobny indeks nie jest potrzebny.
- Po MVP (FR-5), tylko jeśli pojawi się sprzątanie wygasłych linków: indeks na `expires_at`.

Encja `ShortUrl`: `@GeneratedValue(strategy = IDENTITY)`, `createdAt` jako `Instant` ustawiany w aplikacji (`Clock`) lub `@Column(insertable = false, updatable = false)` z defaultem z bazy – rekomendacja: ustawiać w aplikacji, bo wtedy odpowiedź `201` ma `createdAt` bez dodatkowego odczytu.

Pliki Liquibase (`backend/src/main/resources/db/changelog/`):

| Plik | Zawartość | Etap |
|------|-----------|------|
| `db.changelog-master.yaml` | `includeAll` katalogu `changes/` (jak w README) lub jawne `include` (luka #18) | M1 |
| `changes/001-create-short-url.yaml` | `createTable short_url` z nazwanymi constraintami; `rollback: dropTable` (dla `createTable` Liquibase umie wygenerować rollback sam, ale jawny jest czytelniejszy) | M1 |
| `changes/002-...yaml` | kolejne zmiany – **zawsze nowy plik**, nigdy edycja `001` | po MVP, jeśli potrzebne |

FR-4 (wdrożony w T-18) **nie wymagał** nowej migracji – alias trafia do kolumny `code VARCHAR(30)`. FR-5 też jej nie wymaga – kolumna `expires_at` już jest.

## 8. Frontend

### Struktura

```
frontend/src/
├── api/
│   └── shortUrlApi.ts        # createShortUrl(), getShortUrl(); typy DTO; ApiError
├── components/
│   ├── ShortenForm.tsx       # URL, zwijana sekcja "Więcej opcji" (alias, wygasa), "Skróć", walidacja klienta, stan ładowania
│   ├── ShortUrlResult.tsx    # link, "Kopiuj" → "Skopiowano!", statystyki + "Odśwież"
│   └── ErrorMessage.tsx      # komunikat błędu (role="alert")
├── hooks/
│   └── useCopyToClipboard.ts # opcjonalnie: logika Clipboard API + timeout potwierdzenia
├── utils/
│   ├── validateUrl.ts        # walidacja klienta (new URL(), protokół http/https)
│   ├── validateAlias.ts      # FR-4: wzorzec aliasu i szybka kontrola słów zarezerwowanych
│   └── apiErrorMessage.ts    # ProblemDetail → polski komunikat (R-10)
├── App.tsx
├── main.tsx
└── index.css
```

- **Klient API**: cienka warstwa na `fetch` (bez axiosa). Funkcje zwracają typowane dane albo rzucają `ApiError` z polami z `ProblemDetail` (`status`, `title`, `detail`) oraz `retryAfterSeconds` (NFR-4: dodatnia liczba całkowita z nagłówka `Retry-After`; postać z datą HTTP i błędne wartości są ignorowane → `undefined`). Bazowa ścieżka względna `/api` – w dev obsłuży ją proxy Vite (`server.proxy['/api'] = 'http://localhost:8080'`), a w stacku Docker nginx (`location /api/` → `backend:8080`); kod frontendu jest w obu trybach ten sam.
- **Stan**: `useState` w `App` (`result`, `error`, `loading`) przekazywany propsami. Przy jednym ekranie Redux/Zustand/React Query to zbędna złożoność. FR-6 (wdrożone w T-20): mały hook `useRecentLinks` nad `localStorage` z obsługą błędów parsowania.
- **Obsługa błędów**: dla błędu z `ProblemDetail` pokazujemy polski komunikat zależny od statusu (R-10; mapa w `utils/apiErrorMessage.ts`), a angielski `detail` z serwera jako uzupełnienie „Szczegóły”; źródło błędu rozpoznajemy po `ApiError.source` (`problem`/`client`); bez `ProblemDetail` klient (`ApiError`) rozróżnia: brak sieci (status 0) oraz `502`/`503`/`504` → „Serwer jest niedostępny, spróbuj ponownie”; inne `4xx`/`5xx` → „Wystąpił błąd serwera, spróbuj ponownie”; `2xx` o złym kształcie → „Nieoczekiwana odpowiedź serwera, spróbuj ponownie” (z prawdziwym statusem). `429` (NFR-4) rozpoznajemy po samym statusie, także bez `ProblemDetail`: „Za dużo prób. Spróbuj ponownie za N s.” (N z `retryAfterSeconds`), a bez nagłówka „Za dużo prób. Spróbuj ponownie za chwilę.”; nagłówek jest czytelny dla JS dzięki `exposedHeaders(Retry-After)` w CORS backendu. Błąd czyścimy przy kolejnym wysłaniu. Błędy pojedynczego pola pokazujemy przy tym polu (z fokusem; pola opcji najpierw rozwijają sekcję – patrz „Zwijane opcje”), bez globalnego alertu: `400`, w którym wszystkie `errors` dotyczą jednego pola (`alias` albo `expiresAt`), oraz `409` (alias zajęty – jedyne źródło `409` w backendzie; przy kolejnym konflikcie rozróżniać po `type`). Błąd URL-a albo kilku pól → globalny alert. FR-5: `expiresAt` z `datetime-local` (czas lokalny) wysyłamy jako `toISOString()`; walidacja klienta: przyszłość, ≤ `9999-12-31T23:59:59Z`, odrzucenie nieistniejących godzin przy zmianie czasu. Pusty alias nie trafia do żądania. Lista zarezerwowanych w `validateAlias.ts` to tylko podpowiedź – rozstrzyga backend.
- **Zwijane opcje (T-23)**: pola „Własny alias” i „Wygasa” są w sekcji „Więcej opcji”, domyślnie zwiniętej – wzorzec disclosure WAI-ARIA: `<button type="button">` z `aria-expanded` i `aria-controls`, sekcja z atrybutem `hidden` (ukryte pola wypadają z kolejności Tab). Stan zwinięcia nie jest zapamiętywany; wartości zostają w stanie komponentu i są wysyłane także po zwinięciu, a nagłówek pokazuje wypełnione opcje, np. „Więcej opcji (alias, wygasa)”. Błąd walidacji klienta albo z API (`409` alias, `400` `alias`/`expiresAt`) rozwija sekcję i ustawia fokus na pierwszym błędnym polu; gdy zły jest też URL, fokus zostaje na URL (sekcja i tak się rozwija). Przy walidacji klienta `flushSync(() => setOptionsOpen(true))` przed `focus()`, bo ukrytego pola nie da się sfokusować; przy błędzie z API sekcję otwiera „dostosowanie stanu przy zmianie propsa” (`serverError`) w trakcie renderu, więc efekt fokusu widzi już widoczne pole.
- **Kopiowanie**: `navigator.clipboard.writeText`; Clipboard API działa tylko w bezpiecznym kontekście (`localhost` się kwalifikuje). Gdy zawiedzie – komunikat „Nie udało się skopiować, zaznacz link ręcznie”.
- **Dostępność**: `<form onSubmit>` (Enter działa natywnie), `<label htmlFor>` przy polu, `type="url"` z `noValidate` (własne komunikaty zamiast natywnych dymków), `aria-invalid` + `aria-describedby` przy błędzie, `role="alert"`/`aria-live="polite"` dla błędów i „Skopiowano!”, przycisk zablokowany (`disabled`/`aria-busy`) podczas ładowania, widoczny focus, kontrast min. 4.5:1.
- **Responsywność**: jedna kolumna, `max-width` kontenera, zwykły CSS (bez frameworka UI).

## 9. Bezpieczeństwo

| Temat | Rozwiązanie |
|-------|-------------|
| **NFR-2** schematy | Parsowanie `URI`, biała lista `http`/`https`, wymagany host. Odrzucamy `javascript:`, `data:`, `file:`, `ftp:`, adresy względne. Test parametryzowany z listą złośliwych wejść. |
| **NFR-3** pętle | Host docelowy ≠ host `APP_BASE_URL` (case-insensitive; dla `localhost`/`127.0.0.1` porównanie z portem). Opcjonalna lista `app.blocked-hosts`. |
| **CORS (NFR-5)** | `WebMvcConfigurer.addCorsMappings` tylko dla `/api/**`, originy z konfiguracji, metody `GET`, `POST`, `exposedHeaders(Retry-After)` (nagłówek spoza listy CORS-safelisted – bez tego JS nie odczyta go przy `429`). Bez `*` i bez `allowCredentials`. |
| **Rate limiting (NFR-4, wdrożone w T-21)** | Interceptor MVC (`RateLimitInterceptor`) tylko na `POST /api/urls`, domyślnie 30 żądań/1 min/IP (`APP_RATE_LIMIT_REQUESTS`, `APP_RATE_LIMIT_WINDOW`), okno stałe w pamięci (`RateLimiter`). Przekroczenie → `RateLimitExceededException` → `429 Too Many Requests` jako ProblemDetail z `Retry-After` z `GlobalExceptionHandler` (interceptor, nie filtr, bo filtr działa przed `@RestControllerAdvice`). IP z `request.getRemoteAddr()`, aplikacja nie czyta `X-Forwarded-For` sama. W stacku Docker skonfigurowane za nginx: nginx nadpisuje `X-Forwarded-For`, backend ma `SERVER_FORWARD_HEADERS_STRATEGY=native` (Tomcat ufa tylko adresom prywatnym) i nie jest publikowany na hoście – limit liczy się per IP klienta (luka #19). Ograniczenia: stan jednej instancji, do 2× limit na granicy okna, rotacja adresów IPv6 – szczegóły w §5. |
| **Aliasy (FR-4)** | Słowa zarezerwowane (`app.alias.reserved`, porównanie bez wielkości liter) blokują aliasy udające ścieżki systemowe (`/admin`, `/api`, `/error`). Alias jest z definicji przewidywalny – to wybór użytkownika, nie wyciek. Odrzucony alias logujemy na `WARN`, bez URL-a. |
| **Open redirect / phishing** | Skracacz z definicji przekierowuje gdziekolwiek – to „open redirect by design”. Realistycznie: (1) losowe, nieprzewidywalne kody; (2) blokada pętli i niebezpiecznych schematów; (3) rate limiting tworzenia linków (NFR-4, T-21) utrudnia masowe zakładanie linków; (4) ewentualnie lista zablokowanych domen w konfiguracji. Integracja z Google Safe Browsing czy strona pośrednia „Uwaga, opuszczasz serwis” – tylko jako rozszerzenie, poza zakresem edukacyjnego MVP. |
| **Wyciek danych** | Nie zwracamy stack trace’ów w odpowiedziach; nie logujemy pełnych URL-i z query string (luka #12). |
| **SQL injection** | Tylko Spring Data / parametryzowane JPQL – nigdy sklejania stringów. |
| **Sekrety** | Hasła tylko w zmiennych środowiskowych; `DB_USER`/`DB_PASSWORD` w `.env` (w `.gitignore`, w repo tylko `.env.example`). Compose wymaga ich bez wartości domyślnej (`${VAR:?}`). Bez sekretów w Dockerfile (`ENV`/`ARG`), `build.args` i obrazach (`.dockerignore` wyklucza `.env*`). `docker compose config` wypisuje hasła – do sprawdzania używać `--quiet`. |
| **Ekspozycja sieciowa (Docker)** | Porty publikowane tylko na `127.0.0.1` (nginx `8088`, postgres `5432` dla trybu dev) – aplikacja niewidoczna w sieci lokalnej. Backend bez portu na hoście. Kontener backendu działa jako użytkownik `app` (nie root). |
| **Actuator** | Wystawiony tylko `health`; bez szczegółów (`show-details: never` domyślnie). |

## 10. Testy

Piramida (od najliczniejszych):

1. **Jednostkowe (JUnit 5 + Mockito/AssertJ, bez Springa)** – szybkie, większość pokrycia serwisu:
   - `CodeGenerator`: długość 7, tylko znaki base62, różne wyniki;
   - `ValidUrlValidator`: parametryzowane przypadki (poprawne http/https, brak schematu, `javascript:`, `data:`, `ftp:`, brak hosta, spacje, 2048 vs 2049 znaków);
   - `ShortUrlService`: kolizja → ponowienie; 5 kolizji → `CodeGenerationException`; host = base URL → `InvalidUrlException`; nieistniejący kod → `ShortUrlNotFoundException`; poprawne przekierowanie woła `incrementClickCount`; FR-4: alias zarezerwowany (różna wielkość liter) → `ReservedAliasException`, zajęty → `AliasAlreadyExistsException`, `DataIntegrityViolationException` bez potwierdzenia z `existsByCode` → wyjątek leci dalej.
   - `RateLimiter` (NFR-4, sterowany `Clock` w teście): 31. wywołanie w minucie odrzucone, poprawny czas do końca okna, reset po oknie, osobne liczniki per klucz, sprzątanie zakończonych okien, dokładnie `limit` przepuszczonych przy równoległych wywołaniach;
   - `GlobalExceptionHandler`: zaokrąglanie `Retry-After` w górę, min. 1.
2. **Testy warstwy web (`@WebMvcTest` + MockMvc, serwis zamockowany)** – statusy, format `ProblemDetail`, mapowanie JSON, zły JSON → `400`, `GET /favicon.ico` nie trafia do `RedirectController`, `HEAD` nie zwiększa licznika.
3. **Integracyjne (`@SpringBootTest` + Testcontainers PostgreSQL)** – prawdziwy Liquibase i baza:
   - `POST /api/urls` → `201`, rekord w bazie;
   - `GET /{code}` → `302`, `Location`, licznik +1;
   - nieistniejący kod → `404`; niepoprawny URL → `400`;
   - test współbieżności: N równoległych `GET /{code}` → `click_count = N`;
   - FR-4 (`CustomAliasIntegrationTest`): alias → `201` i przekierowanie, zajęty → `409` (także wyścig na `UNIQUE`), wielkość liter rozróżniana, zarezerwowany i niepoprawny → `400`;
   - NFR-4 (`RateLimitIntegrationTest`, `app.rate-limit.requests=3`): `429` + `ProblemDetail` + `Retry-After`, nagłówek widoczny dla dozwolonego originu CORS, niepoprawne żądania też liczą się do limitu, osobny limit per IP, `X-Forwarded-For` ignorowany (testy działają bez `server.forward-headers-strategy`; zachowanie za nginx sprawdza się ręcznie wg skilla `docker-stack`), przekierowania i szczegóły niezablokowane;
   - kontekst startuje z `ddl-auto=validate` (wykrywa rozjazd encja ↔ changeset).
   - Pozostałe testy wysyłają `POST` z `127.0.0.1` i współdzielą konteksty, więc `src/test/resources/config/application.yml` podnosi `app.rate-limit.requests` do `100000` – inaczej domyślne 30/min dawałoby przypadkowe `429`.
   - Kontener współdzielony przez testy (`@ServiceConnection` + statyczny kontener / `@TestConfiguration`), żeby nie startować Postgresa dla każdej klasy.
4. **Frontend (Vitest + React Testing Library + `@testing-library/user-event`)** – wysłanie formularza (mock `fetch`), stan ładowania, wynik z linkiem, „Kopiuj” → „Skopiowano!” (mock `navigator.clipboard`), błąd walidacji klienta, błąd z API (`detail`), `429` z `Retry-After` i bez niego (parsowanie nagłówka i komunikat).
5. **E2E** – poza MVP (ewentualnie Playwright jako rozszerzenie).

Pokrycie: JaCoCo z regułą ≥ 80% dla pakietu `service` (NFR-10), uruchamiane w `./gradlew check`.

## 11. Infrastruktura lokalna i CI

### docker-compose.yml (pełny lokalny stack, PR #33)

Jeden plik, trzy serwisy. Tryb dev używa z niego tylko `postgres` (`docker compose up -d postgres`), całość startuje przez `docker compose up -d --build`.

| Serwis | Obraz / build | Porty | Healthcheck | Zależności |
|--------|---------------|-------|-------------|------------|
| `postgres` | `postgres:16`, `POSTGRES_DB=urlshortener`, `POSTGRES_USER`/`POSTGRES_PASSWORD` z `DB_USER`/`DB_PASSWORD` | `127.0.0.1:5432:5432` (tylko dla `bootRun` z hosta) | `pg_isready` | – |
| `backend` | `build: ./backend` | **brak** (niepublikowany, tylko przez nginx) | `curl` na `/actuator/health` (`start_period: 60s`) | `postgres: service_healthy` |
| `frontend` | `build: ./frontend` (nginx) | `127.0.0.1:${APP_PORT:-8088}:80` | `wget` na `/` | `backend: service_healthy` + `restart: true` |

- **Sekrety:** `DB_USER` i `DB_PASSWORD` są wymagane z `.env` (`${DB_PASSWORD:?Set DB_PASSWORD in .env ...}`), bez wartości domyślnej – compose odmówi każdego polecenia (`up`, `ps`, `logs`, `down`), gdy ich brakuje. Postgres stosuje je tylko przy pierwszym starcie z pustym wolumenem.
- **Zmienne backendu w compose:** `DB_URL=jdbc:postgresql://postgres:5432/urlshortener` (nazwa serwisu, nie `localhost`); `APP_BASE_URL` i `APP_CORS_ALLOWED_ORIGINS` = adres widziany z przeglądarki (`http://localhost:8088`, nie `http://backend:8080`) – z niego powstają krótkie linki i na nim działa blokada pętli NFR-3, więc musi pasować do `APP_PORT`; limity `APP_RATE_LIMIT_*` z `.env`; `SERVER_FORWARD_HEADERS_STRATEGY=native` (rate limiting za nginx, §5).
- **`depends_on` z healthcheckami:** backend czeka na zdrową bazę, nginx na zdrowy backend. `restart: true` przy frontendzie, bo nginx rozwiązuje nazwę `backend` tylko przy starcie – po przebudowie backend może mieć nowe IP i bez restartu nginx zwracałby `502`.
- **Brak `name:` w pliku:** nazwa projektu to nazwa katalogu (`url-shortener`), więc istniejący wolumen `url-shortener_postgres-data` z danymi z trybu dev jest używany dalej (`name:` zmieniłby nazwę wolumenu i dane by „zniknęły”).
- Porty tylko na `127.0.0.1`, wszystkie serwisy `restart: unless-stopped`.

### Obrazy Docker

- **`backend/Dockerfile`** (multi-stage): `eclipse-temurin:21-jdk` → `./gradlew bootJar` z cache mount Gradle (bez testów – Testcontainers nie działa w trakcie budowania obrazu, testy robi CI) → `eclipse-temurin:21-jre`, użytkownik `app`, `ENTRYPOINT` w formie exec (Java jako PID 1 dostaje `SIGTERM`), `-XX:MaxRAMPercentage=75`.
- **`frontend/Dockerfile`** (multi-stage): `node:26-alpine` (major zgodny z `frontend/.nvmrc`) → `npm ci && npm run build` (lint i testy w CI) → `nginx:1.29-alpine` z `dist/` i `nginx.conf`.
- **`frontend/nginx.conf`:** `location = /` → `index.html` z `Cache-Control: no-cache`; `/assets/` (nazwy z hashem) → `max-age=31536000, immutable`; `/api/` → `proxy_pass http://backend:8080` (bez końcowego `/`, ścieżka bez zmian); `location /` → `try_files $uri @backend` (pliki z `public/`, a wszystko inne – krótkie kody, `/actuator/health` – do backendu). Nagłówki proxy: `Host $http_host` (zachowuje port `8088`; `$host` by go zgubił), `X-Forwarded-For $remote_addr` (nadpisany), `X-Forwarded-Proto`. Kolizję krótkiego kodu z plikiem statycznym wykluczają słowa zarezerwowane (`assets`, `favicon`, `index`, `robots`…) i regex kodu bez kropki – nowy plik w `public/` trzeba z nimi sprawdzić.
- Tagi obrazów przypięte (major/minor), nigdy `latest`. Zasady, pułapki i kroki weryfikacji: `.claude/skills/docker-stack/SKILL.md`.
- **Wersja Node.js:** wymagany zakres `^22.22.2 || ^24.15.0 || >=26.0.0` (pole `engines.node` w `frontend/package.json`). To część wspólna pól `engines` Vite 8, Vitest 5 i jsdom 31 (oraz ESLint 10) – starszy Node (np. 20) nie uruchomi narzędzi. Jedynym źródłem wersji dla ludzi i CI jest `frontend/.nvmrc` (obecnie `26`); `nvm use` / `fnm use` w katalogu `frontend/` wybierze właściwą wersję.
- W trybie dev backend i frontend uruchamiamy lokalnie (`./gradlew bootRun`, `npm run dev`); `bootRun` bierze `DB_USER`/`DB_PASSWORD` z `.env` (§5 „Konfiguracja”).

### GitHub Actions (`.github/workflows/ci.yml`)

Wyzwalacze: `push` i `pull_request`. Dwa równoległe joby:

**backend** (`working-directory: backend`):
1. `actions/checkout`
2. `actions/setup-java` (Temurin, Java 21)
3. `gradle/actions/setup-gradle` (cache Gradle)
4. `./gradlew build` (kompilacja, testy jednostkowe i integracyjne – Testcontainers działa na runnerach `ubuntu-latest`, bo mają Dockera; JaCoCo verification)
5. przy porażce: upload raportów testów (`actions/upload-artifact`)

**frontend** (`working-directory: frontend`):
1. `actions/checkout`
2. `actions/setup-node` z `node-version-file: frontend/.nvmrc` (zamiast wersji wpisanej na sztywno), `cache: npm`, `cache-dependency-path: frontend/package-lock.json`
3. `npm ci` → `npm run lint` → `npm test` (w trybie jednorazowym, np. `vitest run`) → `npm run build`

Ochrona `main` (ustawienia GitHub, ręcznie): wymagane zielone oba joby i PR przed merge. Wersje akcji (`@v4` itd.) sprawdź w ich repozytoriach na GitHubie.

CI nie buduje obrazów Docker (luka #23).

## 12. Decyzje architektoniczne (ADR-lite)

| Decyzja | Alternatywy | Uzasadnienie |
|---------|-------------|--------------|
| Monolit warstwowy (controller → service → repository) | Hexagonal/porty-adaptery, mikroserwisy | Wymóg NFR-9; najprostszy model do nauki, wystarczający dla jednej tabeli. |
| Losowy kod base62 (`SecureRandom`) + retry | Sekwencja + base62, hash URL-a | Zgodny z FR-1, nieprzewidywalne kody; kolizje praktycznie nie występują. |
| Nowy kod dla każdego skrócenia | Deduplikacja po URL | Prostsza logika, niezależne statystyki, brak wycieku informacji. |
| Licznik w kolumnie `click_count` + atomowy `UPDATE` | Tabela zdarzeń kliknięć, cache + batch flush | Wystarcza dla MVP (liczba kliknięć); szczegółowa analityka poza zakresem. |
| `302 Found` | `301 Moved Permanently` | Wymóg FR-2; `301` byłby cache’owany przez przeglądarki i psułby licznik oraz FR-5. |
| Schemat tylko z Liquibase, `ddl-auto=validate` | `ddl-auto=update`, Flyway | Wymóg README; wersjonowane, powtarzalne migracje. |
| DTO jako rekordy Javy, mapowanie ręczne | MapStruct, zwracanie encji | NFR-9; mało pól – mapper-generator to zbędna zależność. |
| `ProblemDetail` + `@RestControllerAdvice` | Własny format błędów | Standard RFC 7807/9457 wbudowany w Spring. |
| Reguła NFR-3 w serwisie, nie w adnotacji | Wszystko w `ConstraintValidator` | Zależy od konfiguracji (`APP_BASE_URL`); prostsze testy jednostkowe. |
| Frontend: `useState` + `fetch` | Redux, React Query, axios | Jeden ekran, dwa wywołania API – brak potrzeby dodatkowych bibliotek. |
| Proxy Vite w dev | CORS + bezpośrednie wywołania `:8080` | Same-origin w dev, brak problemów z CORS; CORS i tak skonfigurowany (NFR-5). |
| Testcontainers z PostgreSQL | H2 w testach | Testy na tej samej bazie co lokalnie – brak różnic dialektów i Liquibase. |
| Pełny lokalny stack w jednym `docker-compose.yml` (postgres + backend + frontend), obok trybu dev z samą bazą (PR #33) | Tylko `postgres` w compose (stan MVP), osobny plik compose dla pełnego stacku | Uruchomienie całości jednym poleceniem bez Javy i Node na komputerze; tryb dev z hot reloadem zostaje (`docker compose up -d postgres`). Jeden plik = jedno źródło prawdy i ten sam wolumen danych. |
| Frontend serwowany przez nginx w osobnym obrazie, nginx jako jedyne wejście (reverse proxy `/api` i krótkich linków) | Spring Boot serwujący `dist/` ze `static/` (jeden obraz) | Osobne obrazy odpowiadają osobnym katalogom i jobom CI (backend nie zależy od builda Node); jeden origin bez CORS, jak proxy Vite w dev. Koszt: konfiguracja nagłówków proxy dla rate limitingu (`X-Forwarded-For` + `forward-headers-strategy`). |
| Sekrety DB tylko w `.env` (gitignored), wymagane przez compose bez wartości domyślnej; `bootRun` czyta z `.env` tylko `DB_USER`/`DB_PASSWORD` | Hasło na sztywno w compose, Docker secrets (`*_FILE`), wszystkie klucze `.env` w `bootRun` | Jedno źródło danych logowania dla obu trybów, nic wrażliwego w repo ani obrazach. Docker secrets to rozszerzenie (§13). Ograniczenie do dwóch kluczy chroni tryb dev przed wartościami dockerowymi (`APP_BASE_URL` z portem 8088). |
| Rate limiting: własny licznik z oknem stałym w pamięci, w interceptorze MVC (T-21) | Bucket4j (token bucket), okno przesuwne, filtr servletowy, Redis | Brak nowej zależności, prosty kod do nauki współbieżności; interceptor daje wspólny `ProblemDetail` z `@RestControllerAdvice`. Wada okna stałego (do 2× limit na granicy) akceptowalna przy tej skali. |

## 13. Możliwe rozszerzenia

| Rozszerzenie | Kiedy warto |
|--------------|-------------|
| FR-5 wygasanie, FR-6 lista lokalna, NFR-4 rate limiting | Zaraz po MVP (M4+ w planie). FR-4 (T-18), FR-5 (T-19), FR-6 (T-20) i NFR-4 (T-21) są już wdrożone. |
| Rate limiting współdzielony (np. Bucket4j z magazynem w Redisie) lub okno przesuwne | Dopiero przy wielu instancjach backendu albo gdy skoki 2× limit na granicy okna staną się problemem. Każde nowe reverse proxy przed backendem wymaga `server.forward-headers-strategy` i nadpisywanego `X-Forwarded-For` (jak w compose). |
| Budowanie obrazów Docker w CI (`docker compose build`) | Gdy zmiany w `Dockerfile`/`nginx.conf` zaczną się psuć niezauważenie (luka #23). |
| Docker secrets (`POSTGRES_PASSWORD_FILE` + `spring.config.import=configtree:`) | Gdy hasło nie powinno być widoczne w `docker inspect`. |
| Wdrożenie produkcyjne (HTTPS, rejestr obrazów, hosting) | Poza zakresem wg README §13; obecny compose to tylko lokalny pełny stack. |
| Cache przekierowań (Caffeine in-process; Redis dopiero przy wielu instancjach) | Gdy pomiar NFR-1 pokaże problem – na tej skali raczej nie wystąpi. Uwaga: licznik nadal musi trafiać do bazy. |
| Sprzątanie wygasłych linków (`@Scheduled`) | Po FR-5, gdy tabela zacznie rosnąć. |
| Analityka kliknięć (tabela `click_event`: czas, referrer, user-agent) | Gdy „zaawansowana analityka” przestanie być poza zakresem. |
| Strony błędów HTML dla `404`/`410` przy przekierowaniu | Dla lepszego UX dla użytkowników końcowych. |
| Testy E2E (Playwright) | Po ustabilizowaniu UI. |
| OpenAPI (springdoc) | Gdy API zacznie rosnąć lub będą inni klienci. |
| Konta użytkowników, panel admina, własne domeny | Poza zakresem wg README – dopiero przy zmianie celu projektu. |

---

_Wygenerowane przez agenta architect, 2026-12-03 (aktualizacja po stacku Docker)._
