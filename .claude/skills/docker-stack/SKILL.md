---
name: docker-stack
description: Jak skonteneryzować URL Shortenera i uruchomić całość (PostgreSQL + backend Spring Boot + frontend na nginx) jednym poleceniem `docker compose up -d --build`. Obejmuje Dockerfile backendu i frontendu (multi-stage), konfigurację nginx (SPA, proxy `/api` i krótkich linków), `docker-compose.yml`, `.dockerignore`, `.env.example` i trzymanie danych wrażliwych w zmiennych środowiskowych. Używaj przy pisaniu lub zmianie Dockerfile, docker-compose, nginx, zmiennych `.env`, przy „postaw całość w Dockerze”, „jednym klikiem”, oraz gdy kontener nie startuje, backend nie łączy się z bazą albo nginx zwraca 502.
---

# Cały stack w Dockerze (compose)

Cel: `cp .env.example .env`, uzupełnić `DB_USER` i `DB_PASSWORD`, `docker compose up -d --build` i aplikacja działa pod `http://localhost:8088`. Tryb dev (`docker compose up -d postgres` + `bootRun` + `npm run dev`) nadal działa.

To jest **lokalny pełny stack**, a nie wdrożenie produkcyjne (README §13 dalej wyklucza produkcję). Bez Kubernetesa, Swarma, rejestru obrazów i HTTPS, dopóki wymagania tego nie żądają.

**Źródłem prawdy są pliki w repo** (tabela niżej). Ten skill opisuje zasady, decyzje i pułapki – przed zmianą przeczytaj aktualny plik, nie odtwarzaj go z pamięci.

## Architektura
```
przeglądarka ──► frontend (nginx :80, na hoście 127.0.0.1:${APP_PORT:-8088})
                   ├─ /, /assets/*, favicon…  → pliki z dist/
                   ├─ /api/*                  → backend:8080
                   └─ wszystko inne (/{code}) → backend:8080 (302 / 404 / 410, /actuator/health)
backend (Spring Boot :8080, niepublikowany) ──► postgres:5432 (127.0.0.1:5432 tylko dla dev)
```
Dlaczego tak:
- **Jeden origin** (nginx): frontend woła względne `/api` jak w dev przez proxy Vite, więc nie ma CORS, a krótkie linki działają pod tym samym adresem co UI.
- **Backend niepublikowany na hoście:** jedyna droga do niego prowadzi przez nginx. To ważne dla rate limitingu (niżej).
- Zarezerwowane aliasy (`assets`, `favicon`, `index`, `robots`, `api`… w `application.yml`) chronią przed kolizją krótkiego kodu z plikiem statycznym. Kody mają regex `[a-zA-Z0-9_-]{3,30}`, więc pliki z kropką (`favicon.svg`) nie wpadną do kontrolera. Nowy plik w `public/` = sprawdź, czy nie koliduje.

## Pliki
| Plik | Rola |
|---|---|
| `backend/Dockerfile`, `backend/.dockerignore` | obraz backendu: `eclipse-temurin:21-jdk` → `bootJar` → `eclipse-temurin:21-jre`, użytkownik `app` |
| `frontend/Dockerfile`, `frontend/.dockerignore` | obraz frontendu: `node:<major z .nvmrc>-alpine` → `npm ci && npm run build` → `nginx:<stabilna>-alpine` |
| `frontend/nginx.conf` | routing nginx i nagłówki proxy |
| `docker-compose.yml` | `postgres`, `backend`, `frontend` z healthcheckami |
| `.env.example` | szablon zmiennych, **commitowany**, bez prawdziwych sekretów |
| `.env` | prawdziwe wartości, **nigdy nie commitowany** (jest w `.gitignore`) |

## Dane wrażliwe – zasady (nie do złamania)
- Sekrety (`DB_PASSWORD`, także `DB_USER`) **tylko** w `.env` / zmiennych środowiskowych. Nigdy w Dockerfile (`ENV`, `ARG`), w `docker-compose.yml` jako stała, w `application.yml` ani w obrazie.
- W compose sekret jest **wymagany, bez domyślnej wartości**: `${DB_PASSWORD:?Set DB_PASSWORD in .env (see .env.example)}`. Pusta wartość też zatrzymuje start.
- `.env.example` zawiera klucze i bezpieczne wartości niesekretne (port, limit). Pola `DB_USER` i `DB_PASSWORD` zostają **puste**.
- Oba `.dockerignore` wykluczają `.env` i `.env.*`, żeby `COPY . .` nie wpakował sekretów do obrazu.
- Nie przekazuj sekretów przez `build.args` – zostają w historii obrazu (`docker history`).
- `docker compose config` wypisuje rozwiązane wartości, **także hasła**. Do walidacji używaj `docker compose config --quiet`; pełnego wyniku nie wklejaj do issue/PR/czatu.
- Rozszerzenie na później (nie teraz): Docker secrets (`POSTGRES_PASSWORD_FILE` + `spring.config.import=configtree:`), gdy hasło nie powinno być widoczne w `docker inspect`.

## Dockerfile – zasady
- **Multi-stage:** narzędzia builda (JDK, Node) tylko w pierwszym etapie; obraz końcowy to JRE albo nginx.
- **Backend:** `./gradlew bootJar` (nie `build`) – jeden jar w `build/libs/`, bez testów (Testcontainers nie działa w trakcie budowania obrazu; testy robi CI). `--mount=type=cache,target=/root/.gradle` sprawia, że Gradle i zależności pobierają się raz. `chmod +x gradlew`, bo z Windows bit wykonywania może zginąć. `ENTRYPOINT` w formie exec (`["java", "-jar", ...]`), żeby Java jako PID 1 dostała `SIGTERM`. `USER app` (nie root).
- **Frontend:** `npm ci` (dokładnie wersje z `package-lock.json`), lint i testy nie są częścią obrazu.
- **Tagi:** przypnij major/minor (`node:26-alpine`, `nginx:1.29-alpine`, `postgres:16`), nigdy `latest`. Przy zmianie sprawdź, że tag istnieje: `docker manifest inspect <obraz:tag>`.
- **Healthcheck backendu** używa `curl` – obraz `eclipse-temurin:21-jre` go ma (sprawdzone 2026-12-03). Po zmianie obrazu: `docker run --rm --entrypoint sh <obraz> -c "command -v curl wget"`.

## nginx – zasady
- `proxy_pass http://backend:8080;` **bez** końcowego `/` – ścieżka idzie bez zmian (`/api/urls` → `/api/urls`). `backend` to nazwa serwisu compose.
- `location = /` → `index.html` z `Cache-Control: no-cache`; `/assets/` (nazwy z hashem) → `max-age=31536000, immutable`; `location /` → `try_files $uri @backend` (pliki z `public/` albo krótki kod).
- `proxy_set_header Host $http_host;` – zachowuje port widziany przez przeglądarkę (`localhost:8088`). `$host` gubi port, a `$server_port` to port w kontenerze (80); backend bierze host i port z tego nagłówka.
- `proxy_set_header X-Forwarded-For $remote_addr;` – **nadpisuje**, nie dokleja (`$proxy_add_x_forwarded_for` przepuściłby wartość podrobioną przez klienta).

## Rate limiting za nginx (NFR-4)
Bez dodatkowej konfiguracji backend widzi IP nginx i **wszyscy klienci dzielą jeden limit** (luka #19 w `docs/architecture.md`).
- Backend dostaje `SERVER_FORWARD_HEADERS_STRATEGY=native`. Tomcat (`RemoteIpValve`) bierze wtedy IP klienta z `X-Forwarded-For`, ale tylko od zaufanych proxy – domyślnie adresy prywatne, czyli sieć Dockera.
- Bezpieczne, bo backend nie jest publikowany na hoście (nikt nie ominie nginx), a nginx nadpisuje `X-Forwarded-For`.
- Na Docker Desktop (Windows/macOS) wszystkie żądania z hosta przychodzą z jednego adresu bramki Dockera, więc lokalnie i tak wszyscy mają jeden limit. To oczekiwane.

## Compose – zasady
- **Jeden plik** `docker-compose.yml`; serwis `postgres` zostaje dla trybu dev.
- **Bez `name:` na górze.** Nazwa projektu to nazwa katalogu (`url-shortener`), więc istniejący wolumen `url-shortener_postgres-data` z danymi dev jest używany dalej. `name:` zmieniłby wolumen (dane „znikają”) i wywołał konflikt `container_name`.
- `depends_on` z `condition: service_healthy`: backend czeka na bazę, nginx na backend. Frontend ma dodatkowo `restart: true` – nginx rozwiązuje nazwę `backend` tylko przy starcie, a po przebudowie backend może dostać nowe IP (inaczej 502).
- `APP_BASE_URL` to adres **widziany z przeglądarki** (`http://localhost:8088`), nie `http://backend:8080`. Z niego powstają krótkie linki i na nim działa blokada pętli NFR-3. Musi pasować do `APP_PORT`. `APP_CORS_ALLOWED_ORIGINS` = ten sam adres.
- `DB_URL` używa hosta `postgres` (nazwa serwisu). `localhost` w kontenerze to ten sam kontener.
- Porty publikuj na `127.0.0.1` (aplikacja niewidoczna w sieci lokalnej). Zmień tylko świadomie.
- Logi JSON: `SPRING_PROFILES_ACTIVE: prod` w `backend.environment`.

## Pułapki
- **Każde polecenie compose potrzebuje zmiennych.** Wymagane `${DB_PASSWORD:?...}` sprawdzane są także przy `ps`, `logs`, `down`. Bez `.env` (np. w testach agenta) podawaj je w poleceniu: `DB_USER=... DB_PASSWORD=... docker compose ps`. Nie twórz za użytkownika `.env` z wymyślonym hasłem.
- **Hasło a istniejący wolumen.** `POSTGRES_USER`/`POSTGRES_PASSWORD` działają tylko przy **pierwszym** starcie z pustym wolumenem. Inne dane w `.env` niż przy tworzeniu wolumenu → `password authentication failed`. Rozwiązania: w `.env` dane, z którymi wolumen powstał, albo `docker compose down -v` (**kasuje wszystkie linki** – tylko za zgodą użytkownika).
- **Tryb dev:** `bootRun` czyta z `../.env` tylko `DB_USER` i `DB_PASSWORD` (`tasks.named('bootRun')` w `backend/build.gradle`; zmienna środowiskowa ma pierwszeństwo). Nie rozszerzaj tego na inne klucze (np. `APP_BASE_URL` z portem 8088 zepsułby dev na 8080) ani na testy. Uruchomienie klasy `main` w IntelliJ bez Gradle `.env` nie czyta.
- **`ports are not available ... 5432` zaraz po zmianie `ports`** na Windows: compose odtwarza kontener, a Docker Desktop nie zdążył zwolnić portu. Sprawdź, czy nic innego nie słucha na porcie, i powtórz `docker compose up -d`.
- **502 Bad Gateway** z nginx: backend jeszcze startuje albo padł → `docker compose logs backend`.
- **Zmiany w kodzie nie widać:** bez `--build` compose użyje starego obrazu.
- **`/bin/sh^M: bad interpreter`:** `gradlew` z CRLF; pilnuje tego `backend/.gitattributes`.

## Weryfikacja
```bash
docker compose config --quiet                 # składnia + wymagane zmienne (nie wypisuje sekretów)
docker compose up -d --build --wait           # czeka, aż wszystkie serwisy będą healthy
docker compose ps
curl -i -X POST http://localhost:8088/api/urls -H "Content-Type: application/json" -d '{"url":"https://example.com"}'
curl -i http://localhost:8088/<code>          # 302 + Location: https://example.com
curl -i http://localhost:8088/                # 200, index.html
curl -i http://localhost:8088/actuator/health # "status":"UP"
docker image inspect url-shortener-backend --format '{{json .Config.Env}}'   # brak DB_PASSWORD w obrazie
```
W PowerShell `curl` to alias – używaj `curl.exe` albo `Invoke-WebRequest`.
- Bez zmiennych `docker compose config --quiet` musi zakończyć się błędem o `DB_PASSWORD`.
- `git status` nie pokazuje `.env`.
- Limit per IP za nginx (np. `APP_RATE_LIMIT_REQUESTS=2`): po `429` z hosta żądanie z innego kontenera ma dostać `201` (`docker run --rm --network url-shortener_default curlimages/curl:8.11.1 -s -o /dev/null -w "%{http_code}" -X POST http://frontend/api/urls -H "Content-Type: application/json" -d '{"url":"https://example.com"}'`), a podrobiony `X-Forwarded-For` z hosta nadal `429`. Jeśli inny kontener też dostaje `429`, backend widzi IP nginx – brakuje `SERVER_FORWARD_HEADERS_STRATEGY=native`.
- Testowe linki usuń z bazy po teście (`DELETE ... WHERE original_url = '<testowy URL>'`). Wolumenu nie usuwaj bez zgody użytkownika.

## Dokumentacja i przepływ
- Przy zmianach trzymaj w zgodzie: pliki z tabeli „Pliki”, ten skill, README §9/§10 (instrukcja `.env`, „Całość w Dockerze”, tryb dev, tabela zmiennych) i `CLAUDE.md` → „Komendy”. §13 README nadal: „wdrożenie produkcyjne” poza zakresem.
- Zmiana architektury (porty, routing, nowe serwisy) → po merge'u agent `architect` odświeża `docs/architecture.md`.
- Bez commita przed review i zgodą użytkownika.
