# URL Shortener

Aplikacja webowa do skracania długich adresów URL. Użytkownik wkleja długi link i dostaje krótki adres, np. `http://localhost:8080/aB3xY9k`. Wejście na krótki adres przekierowuje na oryginalny URL.

> Ten dokument opisuje **wymagania** projektu. Jest punktem odniesienia dla mnie i dla agenta AI, który pomaga w implementacji.

---

## Spis treści
1. [Cel projektu](#1-cel-projektu)
2. [Stack technologiczny](#2-stack-technologiczny)
3. [Zakres MVP](#3-zakres-mvp)
4. [Wymagania funkcjonalne](#4-wymagania-funkcjonalne)
5. [API](#5-api)
6. [Model danych](#6-model-danych)
7. [Frontend](#7-frontend)
8. [Wymagania niefunkcjonalne](#8-wymagania-niefunkcjonalne)
9. [Struktura repozytorium](#9-struktura-repozytorium)
10. [Uruchomienie lokalne](#10-uruchomienie-lokalne)
11. [Testy](#11-testy)
12. [CI/CD](#12-cicd)
13. [Poza zakresem](#13-poza-zakresem)
14. [Rozstrzygnięcia](#14-rozstrzygnięcia)

---

## 1. Cel projektu

- Nauka budowy aplikacji full-stack: **React + Spring Boot + PostgreSQL**.
- Dostarczenie działającego skracacza linków z prostym interfejsem i REST API.
- Praktyka dobrych nawyków: testy, migracje bazy, Docker, CI, praca na branchach i PR-ach.

## 2. Stack technologiczny

| Warstwa      | Technologia                                                  |
|--------------|--------------------------------------------------------------|
| Frontend     | React 18+, TypeScript, Vite                                  |
| Backend      | Java 21, Spring Boot 4.x (Web MVC, Data JPA, Validation, Actuator) |
| Baza danych  | PostgreSQL 16                                                |
| Migracje     | Liquibase (changelogi w YAML)                                |
| Build        | Gradle (Groovy DSL) z Gradle Wrapper (backend), npm (frontend) |
| Testy        | JUnit 5, Spring Boot Test, Testcontainers, Vitest + React Testing Library |
| Konteneryzacja | Docker, docker-compose                                     |
| CI           | GitHub Actions                                               |

### Kluczowe zależności backendu (`build.gradle`)

Projekt najlepiej wygenerować przez [start.spring.io](https://start.spring.io) (Project: **Gradle - Groovy**, Language: **Java**, Spring Boot **4.x**, Java **21**), a potem porównać z poniższą listą. Cały kod aplikacji i testów piszemy w **Javie**. Kotlina nie używamy nigdzie, także w skryptach builda.

Faktyczne zależności (Spring Boot 4.2.0, plugin `io.spring.dependency-management`, pluginy `java` i `jacoco`):

| Zakres | Artefakty |
|---|---|
| `implementation` | `spring-boot-starter-actuator`, `spring-boot-starter-data-jpa`, `spring-boot-starter-liquibase`, `spring-boot-starter-validation`, `spring-boot-starter-webmvc` |
| `runtimeOnly` | `org.postgresql:postgresql` |
| `testImplementation` | `spring-boot-starter-actuator-test`, `spring-boot-starter-data-jpa-test`, `spring-boot-starter-liquibase-test`, `spring-boot-starter-validation-test`, `spring-boot-starter-webmvc-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-junit-jupiter`, `org.testcontainers:testcontainers-postgresql` |

> Spring Boot 4 jest podzielony na mniejsze moduły i ma osobne startery, np. `spring-boot-starter-webmvc` czy `spring-boot-starter-liquibase`. Dokładne nazwy artefaktów (szczególnie Testcontainers) sprawdź w projekcie wygenerowanym przez start.spring.io.

## 3. Zakres MVP

Pierwsza wersja aplikacji **musi** pozwalać na:

1. Skrócenie poprawnego adresu URL.
2. Przekierowanie z krótkiego linku na oryginalny adres.
3. Zliczanie kliknięć w link.
4. Podgląd podstawowych informacji o linku (oryginalny URL, data utworzenia, liczba kliknięć).
5. Prosty interfejs webowy do skracania i kopiowania linku.

## 4. Wymagania funkcjonalne

### FR-1: Skracanie URL
- Użytkownik podaje adres URL w formularzu albo przez API.
- System waliduje adres:
  - musi zaczynać się od `http://` lub `https://`,
  - maksymalna długość to 2048 znaków,
  - niepoprawny adres zwraca błąd `400 Bad Request` z czytelnym komunikatem.
- System generuje unikalny **kod** o długości 7 znaków z alfabetu base62 (`[a-zA-Z0-9]`).
- Przy kolizji kodu system generuje nowy kod (maksymalnie 5 prób).
- Odpowiedź zawiera kod i pełny krótki URL.

### FR-2: Przekierowanie
- Wejście na `GET /{code}` przekierowuje na oryginalny URL (`302 Found`).
- Nieistniejący kod zwraca `404 Not Found`.
- Każde poprawne przekierowanie zwiększa licznik kliknięć o 1.

### FR-3: Statystyki linku
- `GET /api/urls/{code}` zwraca szczegóły linku: oryginalny URL, datę utworzenia i liczbę kliknięć.

### FR-4: Własny alias *(opcjonalnie, po MVP)*
- Użytkownik może podać własny kod, np. `moj-link`.
- Alias ma 3–30 znaków `[a-zA-Z0-9-_]`.
- Zajęty alias zwraca `409 Conflict`.
- Zarezerwowane słowa są niedozwolone (porównanie bez względu na wielkość liter): `api`, `admin`, `actuator`, `assets`, `error`, `health`, `static`, `index`, `favicon`, `robots`. Lista jest w `app.alias.reserved` w `application.yml`. `error` blokuje kolizję ze ścieżką błędów Spring Boot (`/error`).
- Alias rozróżnia wielkość liter (`MyLink` ≠ `mylink`). Pusty alias oznacza losowy kod.

### FR-5: Wygasanie linków *(opcjonalnie, po MVP)*
- Użytkownik może ustawić datę wygaśnięcia linku.
- Wygasły link zwraca `410 Gone`.

### FR-6: Lista ostatnich linków *(opcjonalnie, po MVP)*
- Frontend pamięta linki utworzone w tej przeglądarce (localStorage) i wyświetla je jako listę.
- Najwyżej 20 linków, najnowszy na górze, bez duplikatów (ponowne utworzenie przenosi wpis na górę).
- Dane są tylko w tej przeglądarce (klucz `urlShortener.recentLinks.v1`); uszkodzone dane są pomijane, a lista synchronizuje się między kartami.
- Każdy wpis można skopiować; „Wyczyść” usuwa listę po potwierdzeniu.

## 5. API

Bazowy URL backendu: `http://localhost:8080`

### `POST /api/urls` — utwórz krótki link

Request:
```json
{
  "url": "https://example.com/bardzo/dlugi/adres?param=1",
  "alias": "opcjonalny-alias",
  "expiresAt": "2027-01-01T00:00:00Z"
}
```
Pola `alias` i `expiresAt` są opcjonalne (FR-4, FR-5). `expiresAt` to ISO-8601 ze strefą (`Z` albo offset, np. `+02:00`); musi być w przyszłości i nie później niż `9999-12-31T23:59:59Z`. Brak pola albo `null` oznacza link bez wygaśnięcia. Link jest wygasły od chwili `expiresAt` włącznie.

Response `201 Created` z nagłówkiem `Location: /api/urls/{code}`:
```json
{
  "code": "aB3xY9k",
  "shortUrl": "http://localhost:8080/aB3xY9k",
  "originalUrl": "https://example.com/bardzo/dlugi/adres?param=1",
  "createdAt": "2026-11-30T12:00:00Z",
  "expiresAt": null
}
```

### `GET /{code}` — przekierowanie
- `302 Found` z nagłówkiem `Location: <originalUrl>` i `Cache-Control: no-store`
- `404 Not Found` (ProblemDetail), gdy kod nie istnieje
- `HEAD /{code}` zwraca to samo, ale nie zwiększa licznika (R-6)
- Kod w ścieżce musi pasować do `[a-zA-Z0-9_-]{3,30}`, więc np. `/favicon.ico` nie jest traktowane jako kod
- `410 Gone` (ProblemDetail `Short URL has expired`), gdy link wygasł; licznik się nie zmienia, `HEAD` też zwraca `410`

### `GET /api/urls/{code}` — szczegóły linku

Response `200 OK`:
```json
{
  "code": "aB3xY9k",
  "shortUrl": "http://localhost:8080/aB3xY9k",
  "originalUrl": "https://example.com/bardzo/dlugi/adres?param=1",
  "createdAt": "2026-11-30T12:00:00Z",
  "clickCount": 42,
  "expiresAt": null
}
```
- `404 Not Found`, gdy kod nie istnieje.
- Dla wygasłego linku nadal `200` (statystyki pozostają dostępne).

### `GET /actuator/health` — stan aplikacji
- `200 OK` z `{"status":"UP"}` (bez szczegółów). Inne endpointy Actuatora nie są wystawione.

### Kody odpowiedzi `POST /api/urls`

| Status | Kiedy | `detail` |
|---|---|---|
| `201` | link utworzony | — |
| `400` | niepoprawny URL (walidacja pola `url`) | `The provided URL is invalid` + lista `errors` |
| `400` | URL wskazuje na sam skracacz (NFR-3) | `The URL must not point to this service` |
| `400` | niepoprawny alias (walidacja pola `alias`) | `The provided alias is invalid` + lista `errors` |
| `400` | alias zarezerwowany (FR-4) | `This alias is reserved` + `errors: [{"field":"alias", ...}]` |
| `409` | alias zajęty (FR-4) | `Alias is already taken` |
| `400` | `expiresAt` w przeszłości / równe „teraz” albo po `9999-12-31T23:59:59Z` (FR-5) | `The provided expiration date is invalid` + `errors: [{"field":"expiresAt", ...}]` |
| `400` | zły lub pusty JSON, także `expiresAt` bez strefy lub w złym formacie | `Malformed request body` |
| `429` | przekroczony limit tworzenia linków z jednego IP (NFR-4); nagłówek `Retry-After` podaje liczbę sekund do końca okna | `Too many requests, please try again later` |
| `503` | 5 kolizji kodu z rzędu (R-4) | `Could not generate a unique code, please try again` |
| `500` | nieoczekiwany błąd | `An unexpected error occurred` |

### Format błędów

Wszystkie błędy zwracają jednolitą strukturę (RFC 7807 / `ProblemDetail` w Spring Boot), `Content-Type: application/problem+json`. Pole `type` ma domyślną wartość `about:blank`, więc Spring go nie wysyła. Błąd walidacji ma dodatkowo listę `errors` z polem i komunikatem:
```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "The provided URL is invalid",
  "errors": [
    { "field": "url", "message": "The provided URL is invalid" }
  ]
}
```
Pozostałe błędy mają tylko `title`, `status` i `detail`, np. `{"title":"Not Found","status":404,"detail":"Short URL with code 'abc1234' not found"}`.

## 6. Model danych

Tabela `short_url`:

| Kolumna        | Typ            | Ograniczenia                  |
|----------------|----------------|-------------------------------|
| `id`           | `BIGINT` (identity) | PK                       |
| `code`         | `VARCHAR(30)`  | `NOT NULL`, `UNIQUE`          |
| `original_url` | `VARCHAR(2048)`| `NOT NULL`                    |
| `created_at`   | `TIMESTAMPTZ`  | `NOT NULL`, domyślnie `now()` |
| `expires_at`   | `TIMESTAMPTZ`  | `NULL`                        |
| `click_count`  | `BIGINT`       | `NOT NULL`, domyślnie `0`     |

- Unikalność `code` zapewnia constraint `UNIQUE` (`uq_short_url_code`). Tworzy on indeks automatycznie, więc drugiego indeksu nie dodajemy.
- Schemat tworzy wyłącznie **Liquibase**. Hibernate tylko sprawdza zgodność: `spring.jpa.hibernate.ddl-auto=validate`.
- Changelog główny: `src/main/resources/db/changelog/db.changelog-master.yaml`. Dołącza on kolejne pliki z katalogu `changes/`.
- Każda zmiana schematu to **nowy** changeset. Raz wdrożonego changesetu nie edytujemy.
- Każdy changeset ma `id`, `author` i, tam gdzie się da, sekcję `rollback`.

Przykład (`db/changelog/changes/001-create-short-url.yaml`):
```yaml
databaseChangeLog:
  - changeSet:
      id: 001-create-short-url
      author: twoj-login
      changes:
        - createTable:
            tableName: short_url
            columns:
              - column: { name: id, type: BIGINT, autoIncrement: true, constraints: { primaryKey: true } }
              - column: { name: code, type: VARCHAR(30), constraints: { nullable: false, unique: true, uniqueConstraintName: uq_short_url_code } }
              - column: { name: original_url, type: VARCHAR(2048), constraints: { nullable: false } }
              - column: { name: created_at, type: TIMESTAMP WITH TIME ZONE, defaultValueComputed: now(), constraints: { nullable: false } }
              - column: { name: expires_at, type: TIMESTAMP WITH TIME ZONE }
              - column: { name: click_count, type: BIGINT, defaultValueNumeric: 0, constraints: { nullable: false } }
```

Changelog główny (`db/changelog/db.changelog-master.yaml`) wymienia pliki jawnie przez `include`, a nie przez `includeAll`. Dzięki temu kolejność migracji widać w jednym miejscu i nie zależy ona od sortowania nazw plików:
```yaml
databaseChangeLog:
  - include:
      file: db/changelog/changes/001-create-short-url.yaml
```
- Każdy nowy changeset (`002-...`, `003-...`) trzeba **dopisać na końcu tej listy**. Plik, którego nie ma na liście, Liquibase pominie bez ostrzeżenia.
- Licznik kliknięć jest zwiększany atomowo zapytaniem `UPDATE ... SET click_count = click_count + 1`, żeby uniknąć wyścigów przy równoległych kliknięciach.

## 7. Frontend

### Ekran główny
- Pole tekstowe na długi URL i przycisk **„Skróć”**.
- Pola opcjonalne (alias, data wygaśnięcia) w zwijanej sekcji **„Więcej opcji”**, domyślnie zwiniętej; błąd w tych polach ją rozwija.
- Walidacja po stronie klienta: puste pole albo niepoprawny format URL.
- Stan ładowania podczas wysyłania żądania.
- Po sukcesie: krótki link jako klikalny odnośnik i przycisk **„Kopiuj”** (Clipboard API) z potwierdzeniem „Skopiowano!”.
- Czytelne komunikaty błędów z API.

### Wymagania UI
- Responsywny układ (telefon i desktop).
- Dostępność: etykiety pól, obsługa klawiatury (Enter wysyła formularz), odpowiedni kontrast.
- W trybie deweloperskim Vite przekazuje `/api` do backendu przez proxy (`vite.config.ts`).

## 8. Wymagania niefunkcjonalne

| ID     | Wymaganie |
|--------|-----------|
| NFR-1  | **Wydajność:** przekierowanie < 50 ms (p95) lokalnie. |
| NFR-2  | **Bezpieczeństwo:** akceptowane tylko schematy `http`/`https` (blokada `javascript:`, `data:`, `file:` itp.). |
| NFR-3  | **Bezpieczeństwo:** brak przekierowań na własną domenę skracacza (pętle). |
| NFR-4  | **Rate limiting** *(po MVP)*: limit tworzenia linków (`POST /api/urls`) z jednego IP, domyślnie 30/min (okno stałe, w pamięci). IP pochodzi z adresu połączenia; nagłówek `X-Forwarded-For` jest ignorowany. Za reverse proxy trzeba skonfigurować zaufane proxy (`server.forward-headers-strategy`), inaczej wszyscy klienci dzielą jeden limit. |
| NFR-5  | **CORS:** w trybie dev dozwolony tylko origin frontendu. |
| NFR-6  | **Konfiguracja:** dane do bazy i bazowy URL aplikacji w zmiennych środowiskowych, nie w kodzie. |
| NFR-7  | **Logowanie:** strukturalne logi z informacją o tworzeniu linków i błędach. |
| NFR-8  | **Monitoring:** endpoint `GET /actuator/health`. |
| NFR-9  | **Jakość kodu:** warstwy controller → service → repository; DTO oddzielone od encji. |
| NFR-10 | **Pokrycie testami:** logika serwisu ≥ 80%. |

## 9. Struktura repozytorium

```
.
├── backend/
│   ├── src/main/java/pl/zsz/urlshortener/
│   │   ├── controller/
│   │   ├── service/
│   │   ├── repository/
│   │   ├── model/          # encje JPA
│   │   ├── dto/            # rekordy API + walidator URL (dto/validation)
│   │   ├── config/         # AppProperties, CORS, Clock, RateLimiter + RateLimitInterceptor
│   │   └── exception/      # globalny handler błędów
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   └── db/changelog/
│   │       ├── db.changelog-master.yaml
│   │       └── changes/    # changesety Liquibase (001-..., 002-...)
│   ├── build.gradle
│   ├── settings.gradle
│   ├── gradlew / gradlew.bat
│   ├── gradle/wrapper/
│   └── Dockerfile          # obraz backendu (JDK build → JRE runtime)
├── frontend/
│   ├── src/
│   │   ├── components/
│   │   ├── api/            # klient HTTP
│   │   └── App.tsx
│   ├── package.json
│   ├── vite.config.ts
│   ├── Dockerfile          # obraz frontendu (npm build → nginx)
│   └── nginx.conf          # serwuje dist/, przekazuje /api i krótkie linki do backendu
├── docs/                   # architektura, plan, pomiary i przeglądy (performance, security-review, accessibility)
├── docker-compose.yml      # postgres + backend + frontend; sekrety z .env
├── .env.example            # szablon zmiennych (skopiuj do .env, którego nie commitujemy)
├── .github/workflows/ci.yml
├── CLAUDE.md               # instrukcje dla agenta AI
└── README.md
```

## 10. Uruchomienie lokalne

### Wymagania
- Docker + Docker Compose (oba tryby)
- Java 21+ (tylko tryb deweloperski)
- Node.js `^22.22.2 || ^24.15.0 || >=26`, wersja w `frontend/.nvmrc` (tylko tryb deweloperski)

Są dwa tryby:
- **Całość w Dockerze**: jedno polecenie, bez Javy i Node na komputerze. Dobre do uruchomienia i pokazania aplikacji.
- **Tryb deweloperski**: w Dockerze jest tylko baza, a backend i frontend działają lokalnie z hot reloadem. Dobre do pisania kodu.

Oba tryby biorą dane logowania do bazy (`DB_USER`, `DB_PASSWORD`) z pliku `.env`, więc zacznij od niego. `docker compose` czyta cały plik, a `bootRun` tylko te dwie zmienne.

### Plik `.env` (raz, przed pierwszym uruchomieniem)
```bash
cp .env.example .env        # Windows PowerShell: Copy-Item .env.example .env
```
Otwórz `.env` i uzupełnij puste wartości:

| Zmienna | Co wpisać |
|---|---|
| `DB_USER` | nazwa użytkownika bazy, np. `urlshortener` |
| `DB_PASSWORD` | hasło do bazy; wygeneruj losowe: `openssl rand -base64 24` albo w PowerShell `[Convert]::ToBase64String((1..24 \| ForEach-Object { Get-Random -Maximum 256 }))` |
| `APP_PORT`, `APP_BASE_URL` | port i adres aplikacji w Dockerze; domyślnie `8088` i `http://localhost:8088`, muszą do siebie pasować |
| `APP_RATE_LIMIT_REQUESTS`, `APP_RATE_LIMIT_WINDOW` | limit tworzenia linków (NFR-4), domyślnie `30` na `1m` |

Zasady:
- `.env` zawiera hasło, dlatego jest w `.gitignore` i **nigdy go nie commitujemy**. W repo jest tylko `.env.example` z pustym hasłem.
- `docker compose` czyta `.env` sam. Bez `DB_USER` i `DB_PASSWORD` odmówi startu z komunikatem `Set DB_PASSWORD in .env`. Dotyczy to każdego polecenia `docker compose` (`up`, `ps`, `logs`, `down`).
- Postgres ustawia użytkownika i hasło tylko przy **pierwszym** starcie, gdy wolumen z danymi jest pusty. Jeśli baza powstała wcześniej z `postgres`/`postgres` (domyślne wartości sprzed `.env`), wpisz w `.env` właśnie te dane albo usuń wolumen: `docker compose down -v` (**kasuje wszystkie zapisane linki**).
- Nie wklejaj nigdzie wyniku `docker compose config`, bo pokazuje hasła. Do sprawdzenia pliku używaj `docker compose config --quiet`.

### Całość w Dockerze
```bash
docker compose up -d --build       # buduje obrazy i uruchamia postgres, backend i frontend (nginx)
docker compose ps                  # wszystkie trzy: "running (healthy)"; pierwszy start trwa ~1–2 min
```
Aplikacja działa pod **http://localhost:8088**: interfejs, API (`/api/...`) i krótkie linki (`http://localhost:8088/{code}`) pod jednym adresem. nginx serwuje zbudowany frontend i przekazuje `/api` oraz krótkie linki do backendu. Backend nie jest dostępny bezpośrednio z hosta.

| Polecenie | Do czego |
|---|---|
| `docker compose up -d --build` | start albo przebudowa po zmianie kodu (bez `--build` zostanie stary obraz) |
| `docker compose logs -f backend` | logi backendu (np. przy `502 Bad Gateway` z nginx) |
| `docker compose stop` | zatrzymanie, dane zostają |
| `docker compose down` | usunięcie kontenerów, dane zostają w wolumenie `postgres-data` |
| `docker compose down -v` | usunięcie kontenerów **i danych** |

Zmiana wartości w `.env` (np. limitu) wymaga `docker compose up -d`, żeby kontener dostał nowe zmienne. W IntelliJ możesz też uruchomić całość ikoną ▶ obok `services:` w `docker-compose.yml`.

### Tryb deweloperski
```bash
# 1. Baza danych (status "healthy" w: docker compose ps)
docker compose up -d postgres

# 2. Backend (http://localhost:8080), osobny terminal
cd backend
./gradlew bootRun          # Windows PowerShell: .\gradlew.bat bootRun

# 3. Frontend (http://localhost:5173), osobny terminal
cd frontend
nvm use                    # opcjonalnie; nvm (Linux/macOS) czyta .nvmrc, nvm-windows wymaga wersji: nvm use <wersja z .nvmrc>
npm install
npm run dev
```
Frontend w trybie dev przekazuje `/api` do `http://localhost:8080` (proxy Vite). Krótkie linki (`http://localhost:8080/{code}`) obsługuje bezpośrednio backend.

Ustawienie zmiennej w PowerShell przed `bootRun`: `$env:APP_BASE_URL = "http://localhost:8081"`, w bashu: `APP_BASE_URL=http://localhost:8081 ./gradlew bootRun`.

`bootRun` bierze `DB_USER` i `DB_PASSWORD` z `.env` (fragment `tasks.named('bootRun')` w `backend/build.gradle`), więc łączy się z bazą z tymi samymi danymi co compose. Pozostałe wartości z `.env` (np. `APP_BASE_URL` z portem 8088) dotyczą tylko Dockera i do `bootRun` nie trafiają. Zmienna ustawiona w terminalu albo w Run Configuration w IntelliJ ma pierwszeństwo przed `.env`. Bez `.env` `bootRun` używa domyślnych `postgres`/`postgres`. Uruchomienie aplikacji przyciskiem ▶ na klasie `main` w IntelliJ (bez Gradle) **nie czyta** `.env`: wpisz wtedy `DB_USER` i `DB_PASSWORD` w Run Configuration (pole *Environment variables*).

### Zmienne środowiskowe

| Zmienna            | Domyślnie                                      | Opis                      |
|--------------------|------------------------------------------------|---------------------------|
| `DB_URL`           | `jdbc:postgresql://localhost:5432/urlshortener` | Adres bazy                |
| `DB_USER`          | `postgres`                                     | Użytkownik bazy           |
| `DB_PASSWORD`      | `postgres`                                     | Hasło (tylko lokalnie!)   |
| `APP_BASE_URL`     | `http://localhost:8080`                        | Prefiks krótkich linków; jego host (i port dla localhost) blokuje pętle (R-2) |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:5173`                | Originy dopuszczone przez CORS dla `/api/**`, kilka rozdzielonych przecinkiem (NFR-5) |
| `APP_RATE_LIMIT_REQUESTS` | `30`                                       | Ile linków można utworzyć z jednego IP w jednym oknie (NFR-4) |
| `APP_RATE_LIMIT_WINDOW` | `1m`                                         | Długość okna limitu (format `Duration` Springa, np. `30s`, `1m`) |
| `SPRING_PROFILES_ACTIVE` | (brak)                                      | `prod` włącza logi JSON (format logstash); bez profilu logi są czytelne |
| `APP_PORT`         | `8088`                                         | Tylko Docker: port na hoście, pod którym nginx wystawia całą aplikację |

Domyślne wartości z tabeli dotyczą `bootRun`. W `docker-compose.yml` `DB_USER` i `DB_PASSWORD` **nie mają** wartości domyślnych (muszą być w `.env`), `DB_URL` wskazuje na serwis `postgres`, `APP_BASE_URL` i `APP_CORS_ALLOWED_ORIGINS` to `http://localhost:8088`, a `SERVER_FORWARD_HEADERS_STRATEGY=native` pozwala backendowi poznać IP klienta zza nginx (rate limiting, NFR-4).

## 11. Testy

### Backend
- **Testy jednostkowe** serwisu: generowanie kodu, walidacja, obsługa kolizji.
- **Testy integracyjne** (Testcontainers + prawdziwy Postgres):
  - utworzenie linku → `201`,
  - przekierowanie → `302` i wzrost licznika,
  - nieistniejący kod → `404`,
  - niepoprawny URL → `400`.
- Testy warstwy web (`@WebMvcTest`): statusy, ProblemDetail, routing, `HEAD` bez liczenia kliknięcia.
- Uruchomienie: `cd backend && ./gradlew test`, a pełny build z testami: `./gradlew build` (Windows: `.\gradlew.bat`). Testcontainers wymaga działającego Dockera.
- Pokrycie (NFR-10): JaCoCo, raport w `backend/build/reports/jacoco/test/html/index.html`. `./gradlew build` (przez `check`) kończy się błędem, gdy pokrycie linii lub gałęzi pakietu `service` spadnie poniżej 80%.
- Wydajność (NFR-1): wynik i sposób powtórzenia pomiaru w `docs/performance.md`.

### Frontend
- Testy komponentów (Vitest + React Testing Library): wysłanie formularza, wyświetlenie wyniku, obsługa błędu.
- Uruchomienie: `cd frontend && npm test`, lint: `npm run lint`, build: `npm run build`

## 12. CI/CD

GitHub Actions (`.github/workflows/ci.yml`) przy każdym PR oraz przy pushu do `main`:
1. Build i testy backendu (`./gradlew build`, Java 21 Temurin) z cache Gradle (`gradle/actions/setup-gradle`), w tym próg pokrycia JaCoCo. Przy porażce raporty testów trafiają do artefaktu `backend-reports`.
2. Lint, testy i build frontendu (`npm ci && npm run lint && npm test && npm run build`) na Node z `frontend/.nvmrc`.
3. Merge do `main` tylko przy zielonym CI.


## 13. Poza zakresem

Na razie projekt **nie** obejmuje:
- kont użytkowników i logowania,
- panelu administracyjnego,
- zaawansowanej analityki (geolokalizacja, urządzenia, referrery),
- własnych domen,
- wdrożenia produkcyjnego.

## 14. Rozstrzygnięcia

Decyzje doprecyzowujące wymagania. Uzasadnienia są w `docs/architecture.md`, sekcja 3.

| # | Temat | Decyzja |
|---|-------|---------|
| R-1 | Walidacja URL (FR-1, NFR-2) | `trim()`, długość 1–2048, parsowanie przez `java.net.URI`, schemat `http`/`https` bez względu na wielkość liter, niepusty host. Inaczej `400`. |
| R-2 | Pętle przekierowań (NFR-3) | Gdy host URL-a (bez względu na wielkość liter) równa się hostowi z `APP_BASE_URL`, zwracamy `400`. Dla hostów lokalnych porównujemy też port. |
| R-3 | Ten sam URL skracany kilka razy | Za każdym razem powstaje **nowy** kod z osobnymi statystykami. |
| R-4 | Wyczerpanie 5 prób generowania kodu | `503 Service Unavailable` (ProblemDetail) i log `ERROR`. |
| R-5 | Pozostałe błędy | Zły lub pusty JSON daje `400`, nieobsłużony wyjątek `500` z ogólnym komunikatem, bez stack trace. Wszystkie błędy zwraca `@RestControllerAdvice` jako ProblemDetail. |
| R-6 | Liczenie kliknięć | Liczymy tylko `GET /{code}`, `HEAD` nie zwiększa licznika. Odpowiedź `302` ma nagłówek `Cache-Control: no-store`. |
| R-7 | Podgląd statystyk w UI (MVP pkt 4) | Po skróceniu linku karta wyniku pokazuje oryginalny URL, datę utworzenia i liczbę kliknięć oraz przycisk „Odśwież” (`GET /api/urls/{code}`). Bez routera. |
| R-8 | Daty w API | Typ `Instant`, format ISO-8601 w UTC (np. `2026-11-30T12:00:00Z`). |
| R-9 | Pakiet bazowy | `pl.zsz.urlshortener`. |
| R-10 | Język komunikatów API | Pole `detail` w ProblemDetail jest **po angielsku**. Teksty interfejsu (przyciski, etykiety, komunikaty frontendu) zostają po polsku. |
| R-11 | Changelog główny Liquibase | Jawne `include` każdego pliku z `changes/` w kolejności prefiksów, bez `includeAll`. Nowy changeset dopisujemy na końcu listy w `db.changelog-master.yaml`. |
| R-12 | Uruchomienie całości w Dockerze | Pełny lokalny stack w jednym `docker-compose.yml`: `postgres` + `backend` + `frontend` (nginx z `dist/`). nginx to jedyne wejście (`127.0.0.1:8088`) i przekazuje `/api` oraz krótkie linki do backendu, który nie ma portu na hoście. `DB_USER` i `DB_PASSWORD` są tylko w `.env` (nie commitujemy), bez wartości domyślnych w compose. To nie jest wdrożenie produkcyjne (§13). |

---