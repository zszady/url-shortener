---
name: docker-stack
description: Jak skonteneryzować URL Shortenera i uruchomić całość (PostgreSQL + backend Spring Boot + frontend na nginx) jednym poleceniem `docker compose up -d --build`. Obejmuje Dockerfile backendu i frontendu (multi-stage), konfigurację nginx (SPA, proxy `/api` i krótkich linków), `docker-compose.yml`, `.dockerignore`, `.env.example` i trzymanie danych wrażliwych w zmiennych środowiskowych. Używaj przy pisaniu lub zmianie Dockerfile, docker-compose, nginx, zmiennych `.env`, przy „postaw całość w Dockerze”, „jednym klikiem”, oraz gdy kontener nie startuje, backend nie łączy się z bazą albo nginx zwraca 502.
---

# Cały stack w Dockerze (compose)

Cel: `cp .env.example .env`, uzupełnić `DB_USER` i `DB_PASSWORD`, `docker compose up -d --build` i aplikacja działa pod `http://localhost:8088`. Tryb dev (`docker compose up -d postgres` + `bootRun` + `npm run dev`) nadal działa jak dotąd.

To jest **lokalny pełny stack**, a nie wdrożenie produkcyjne (README §13 dalej wyklucza produkcję). Bez Kubernetesa, Swarma, rejestru obrazów i HTTPS, dopóki wymagania tego nie żądają.

## Architektura
```
przeglądarka ──► frontend (nginx :80, na hoście 127.0.0.1:8088)
                   ├─ /, /assets/*, favicon…  → pliki z dist/
                   ├─ /api/*                  → backend:8080
                   └─ wszystko inne (/{code}) → backend:8080 (przekierowanie 302 / 404 / 410)
backend (Spring Boot :8080, niepublikowany) ──► postgres:5432 (127.0.0.1:5432 tylko dla dev)
```
Dlaczego tak:
- **Jeden origin** (nginx): frontend woła względne `/api` jak w dev przez proxy Vite, więc nie ma CORS, a krótkie linki `http://localhost:8088/{code}` działają pod tym samym adresem co UI.
- **Backend niepublikowany na hoście:** jedyna droga do niego prowadzi przez nginx. To ważne dla rate limitingu (niżej).
- Zarezerwowane aliasy (`assets`, `favicon`, `index`, `robots`, `api`… w `application.yml`) chronią przed kolizją krótkiego kodu z plikiem statycznym. Nowy plik w `public/` = sprawdź, czy jego nazwa jest zarezerwowana.

## Pliki
| Plik | Rola |
|---|---|
| `backend/Dockerfile`, `backend/.dockerignore` | obraz backendu |
| `frontend/Dockerfile`, `frontend/.dockerignore` | obraz frontendu (build Vite + nginx) |
| `frontend/nginx.conf` | routing nginx |
| `docker-compose.yml` | rozszerzony o `backend` i `frontend` (serwis `postgres` zostaje) |
| `.env.example` | szablon zmiennych, **commitowany**, bez prawdziwych sekretów |
| `.env` | prawdziwe wartości, **nigdy nie commitowany** (jest w `.gitignore`) |

## Dane wrażliwe – zasady (nie do złamania)
- Sekrety (`DB_PASSWORD`, także `DB_USER`) **tylko** w `.env` / zmiennych środowiskowych. Nigdy w Dockerfile (`ENV`, `ARG`), w `docker-compose.yml` jako stała, w `application.yml` ani w obrazie.
- W compose sekret jest **wymagany, bez domyślnej wartości**: `${DB_PASSWORD:?Set DB_PASSWORD in .env (see .env.example)}`. Brak wartości (także pusta) zatrzymuje `docker compose` z czytelnym błędem zamiast cicho użyć `postgres`.
- `.env.example` zawiera klucze i bezpieczne wartości niesekretne (port, limit). Pole hasła zostaje **puste**.
- `.dockerignore` wyklucza `.env` i `.env.*`, żeby `COPY . .` nie wpakował sekretów do obrazu.
- Nie przekazuj sekretów przez `build.args` – zostają w historii obrazu (`docker history`).
- `docker compose config` wypisuje rozwiązane wartości, **także hasła**. Do walidacji używaj `docker compose config --quiet`; pełnego wyniku nie wklejaj do issue/PR/czatu.
- Hasło generuj losowo, np. `openssl rand -base64 24` albo w PowerShell: `[Convert]::ToBase64String((1..24 | ForEach-Object { Get-Random -Maximum 256 }))`.
- Rozszerzenie na później (nie teraz): Docker secrets (`POSTGRES_PASSWORD_FILE` + `spring.config.import=configtree:`), gdy hasło nie powinno być widoczne w `docker inspect`.

## `backend/Dockerfile`
```dockerfile
# syntax=docker/dockerfile:1
# Build stage: full JDK + Gradle wrapper. Tests run in CI (Testcontainers needs Docker, not available inside a build).
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew
# Dependencies in a separate layer: changing src/ does not re-download them.
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar

# Runtime stage: JRE only, non-root user.
FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
USER app
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
```
- `bootJar` (a nie `build`) nie uruchamia testów i tworzy jeden plik w `build/libs/`. Jeśli jest tam też `*-plain.jar`, `COPY *.jar app.jar` się wysypie – wtedy wskaż plik dokładnie.
- Forma exec `ENTRYPOINT [...]`: Java jest PID 1 i dostaje `SIGTERM` przy `docker compose stop` (łagodne zamknięcie).
- `gradlew` musi mieć końce linii LF – pilnuje tego `backend/.gitattributes`. Błąd `/bin/sh^M: bad interpreter` = CRLF.
- Healthcheck w compose woła `/actuator/health` przez `curl`. Obraz `eclipse-temurin:21-jre` ma `curl` i `wget` (sprawdzone 2026-12-03). Po zmianie obrazu bazowego sprawdź ponownie: `docker run --rm --entrypoint sh <obraz> -c "command -v curl wget"`.

`backend/.dockerignore`:
```
build/
.gradle/
out/
.idea/
*.iml
.env
.env.*
```

## `frontend/Dockerfile`
```dockerfile
# syntax=docker/dockerfile:1
# Node major version must match frontend/.nvmrc.
FROM node:26-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:1.29-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
```
- `npm ci` (a nie `npm install`) instaluje dokładnie to, co w `package-lock.json`.
- Tagi obrazów: przypnij major/minor (`node:26-alpine`, `nginx:1.29-alpine`, `postgres:16`), nigdy `latest`. Przed użyciem sprawdź na Docker Hub, czy tag istnieje (wersja Node z `frontend/.nvmrc`, aktualna stabilna gałąź nginx).
- Testy i lint frontendu nie są częścią obrazu – robi je CI.

`frontend/.dockerignore`:
```
node_modules/
dist/
coverage/
.env
.env.*
```

## `frontend/nginx.conf`
```nginx
server {
    listen 80;
    server_name _;
    root /usr/share/nginx/html;

    gzip on;
    gzip_types text/css application/javascript application/json image/svg+xml;

    # Inherited by every proxy_pass below.
    proxy_set_header Host $host;
    # Overwrite (not append): the backend trusts this header, so a client must not be able to inject its own value.
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_set_header X-Forwarded-Host $host;
    proxy_set_header X-Forwarded-Port $server_port;

    # SPA entry point. Never cached, so a new deploy is picked up immediately.
    location = / {
        try_files /index.html =404;
        add_header Cache-Control "no-cache";
    }

    # Vite assets have a content hash in the file name, so they can be cached forever.
    location /assets/ {
        try_files $uri =404;
        add_header Cache-Control "public, max-age=31536000, immutable";
    }

    location /api/ {
        proxy_pass http://backend:8080;
    }

    # Static files from public/ (favicon, robots...) first; everything else is a short code for the backend.
    location / {
        try_files $uri @backend;
    }

    location @backend {
        proxy_pass http://backend:8080;
    }
}
```
- `proxy_pass http://backend:8080;` **bez** końcowego `/` przekazuje ścieżkę bez zmian (`/api/urls` → `/api/urls`).
- `backend` to nazwa serwisu z compose – wewnątrz sieci Dockera działa jak nazwa hosta.
- Odpowiedzi błędów (`404`/`410` jako `ProblemDetail`) przechodzą z backendu bez zmian.

## Rate limiting za nginx (NFR-4)
Bez dodatkowej konfiguracji backend widzi IP nginx i **wszyscy klienci dzielą jeden limit** (luka #19 w `docs/architecture.md`).
- Backend dostaje `SERVER_FORWARD_HEADERS_STRATEGY=native`. Tomcat (`RemoteIpValve`) bierze wtedy IP klienta z `X-Forwarded-For`, ale tylko od zaufanych proxy – domyślnie adresy prywatne, czyli sieć Dockera.
- To jest bezpieczne, bo: backend nie jest publikowany na hoście (nikt nie ominie nginx), a nginx **nadpisuje** `X-Forwarded-For` wartością `$remote_addr` (nie dokleja do nagłówka klienta).
- Na Docker Desktop (Windows/macOS) wszystkie żądania z hosta przychodzą z jednego adresu bramki Dockera, więc lokalnie i tak wszyscy mają jeden limit. To oczekiwane.

## `docker-compose.yml`
Rozszerz istniejący plik – nie twórz drugiego. Serwis `postgres` zostaje (dev nadal robi `docker compose up -d postgres`).
```yaml
# Full local stack: docker compose up -d --build  (UI: http://localhost:8088)
# Dev database only: docker compose up -d postgres
# Secrets come from .env (copy .env.example); compose refuses to start without them.
# No top-level "name:" on purpose: the project name stays "url-shortener" (directory name),
# so the existing volume url-shortener_postgres-data with the dev data is reused.
services:
  postgres:
    image: postgres:16
    container_name: urlshortener-postgres
    environment:
      POSTGRES_DB: urlshortener
      POSTGRES_USER: ${DB_USER:?Set DB_USER in .env (see .env.example)}
      POSTGRES_PASSWORD: ${DB_PASSWORD:?Set DB_PASSWORD in .env (see .env.example)}
    ports:
      - "127.0.0.1:5432:5432"   # dev only (bootRun on the host); localhost-only, not the whole network
    volumes:
      - postgres-data:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U $${POSTGRES_USER} -d $${POSTGRES_DB}"]
      interval: 5s
      timeout: 5s
      retries: 10
      start_period: 10s
    restart: unless-stopped

  backend:
    build: ./backend
    environment:
      DB_URL: jdbc:postgresql://postgres:5432/urlshortener
      DB_USER: ${DB_USER:?Set DB_USER in .env (see .env.example)}
      DB_PASSWORD: ${DB_PASSWORD:?Set DB_PASSWORD in .env (see .env.example)}
      APP_BASE_URL: ${APP_BASE_URL:-http://localhost:8088}
      APP_CORS_ALLOWED_ORIGINS: ${APP_BASE_URL:-http://localhost:8088}
      APP_RATE_LIMIT_REQUESTS: ${APP_RATE_LIMIT_REQUESTS:-30}
      APP_RATE_LIMIT_WINDOW: ${APP_RATE_LIMIT_WINDOW:-1m}
      SERVER_FORWARD_HEADERS_STRATEGY: native
    depends_on:
      postgres:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "curl -fsS http://localhost:8080/actuator/health || exit 1"]
      interval: 10s
      timeout: 5s
      retries: 10
      start_period: 60s   # first start runs Liquibase migrations
    restart: unless-stopped

  frontend:
    build: ./frontend
    ports:
      - "127.0.0.1:${APP_PORT:-8088}:80"
    depends_on:
      backend:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "wget -qO- http://127.0.0.1/ > /dev/null || exit 1"]
      interval: 10s
      timeout: 5s
      retries: 5
    restart: unless-stopped

volumes:
  postgres-data:
```
- `depends_on` z `condition: service_healthy`: backend startuje dopiero, gdy baza odpowiada, a nginx, gdy backend jest zdrowy. Bez tego pierwszy start kończy się błędem połączenia.
- `APP_BASE_URL` to adres **widziany z przeglądarki** (`http://localhost:8088`), a nie `http://backend:8080`. Z niego powstają krótkie linki i na nim działa blokada pętli NFR-3. Musi się zgadzać z `APP_PORT`.
- `DB_URL` używa hosta `postgres` (nazwa serwisu). `localhost` w kontenerze oznacza ten sam kontener.
- Porty publikuj na `127.0.0.1`, żeby aplikacja nie była widoczna w sieci lokalnej. Zmień tylko świadomie.
- Logi JSON: dopisz `SPRING_PROFILES_ACTIVE: prod` w `backend.environment`, jeśli chcesz je w kontenerze.

## `.env.example`
Aktualna wersja jest w repo (`.env.example`); trzymaj ją w zgodzie z tabelą w README §10.
```dotenv
# Copy to .env and fill in the empty values. Never commit .env (it is in .gitignore).
# docker compose reads this file automatically. ./gradlew bootRun does NOT read it.

# Database credentials (sensitive). No default on purpose: docker compose refuses to start without them.
DB_USER=
DB_PASSWORD=

# Address of the app as seen from the browser; must match APP_PORT.
APP_PORT=8088
APP_BASE_URL=http://localhost:8088

# NFR-4 rate limit for POST /api/urls per client IP.
APP_RATE_LIMIT_REQUESTS=30
APP_RATE_LIMIT_WINDOW=1m
```
`.gitignore` już ignoruje `.env` i `.env.*` z wyjątkiem `.env.example` – sprawdź, że tak zostało.

## Pułapki
- **Każde polecenie compose potrzebuje zmiennych.** Wymagane `${DB_PASSWORD:?...}` sprawdzane są także przy `ps`, `logs`, `down`. Bez `.env` w testach podawaj je w poleceniu: `DB_USER=... DB_PASSWORD=... docker compose ps`.
- **Nie dodawaj `name:` na górze compose.** Zmieniłby nazwę projektu i wolumenu (`url-shortener_postgres-data`) – użytkownik „straciłby” dane dev (wolumen zostaje, ale nieużywany), a `container_name` zgłosiłby konflikt.
- **`ports are not available ... 5432` zaraz po zmianie `ports`** na Windows: compose odtwarza kontener, a Docker Desktop nie zdążył zwolnić portu. Sprawdź, czy nic innego nie słucha na porcie, i po prostu powtórz `docker compose up -d`.
- **Hasło a istniejący wolumen.** `POSTGRES_USER`/`POSTGRES_PASSWORD` działają tylko przy **pierwszym** starcie z pustym wolumenem. Jeśli wolumen `postgres-data` powstał z `postgres`/`postgres`, a w `.env` jest nowe hasło, backend dostanie `password authentication failed`. Rozwiązania: w `.env` wpisz stare dane albo usuń wolumen `docker compose down -v` (**kasuje wszystkie linki** – zapytaj użytkownika).
- **Dev po zmianie.** `bootRun` nie czyta `.env`. Jeśli hasło w `.env` jest inne niż domyślne `postgres`, ustaw w terminalu `$env:DB_PASSWORD = "..."` (PowerShell) albo w Run Configuration IntelliJ.
- **Konflikt portów.** Lokalny `bootRun` na 8080 nie koliduje (backend w Dockerze nie jest publikowany), ale `5432` zajęty przez inny Postgres – tak.
- **502 Bad Gateway** z nginx: backend jeszcze startuje albo padł → `docker compose logs backend`.
- **Zmiana kodu nie widać:** bez `--build` compose użyje starego obrazu.
- **`gradlew` w Windows:** CRLF albo brak bitu wykonywania (stąd `chmod +x` w Dockerfile).

## Weryfikacja
```bash
docker compose config --quiet                 # składnia + wymagane zmienne (nie wypisuje sekretów)
docker compose up -d --build
docker compose ps                             # wszystkie trzy: running (healthy)
curl -i -X POST http://localhost:8088/api/urls -H "Content-Type: application/json" -d '{"url":"https://example.com"}'
curl -i http://localhost:8088/<code>          # 302 + Location: https://example.com
curl -i http://localhost:8088/                # 200, index.html
curl -i http://localhost:8088/actuator/health # {"status":"UP"}
docker image inspect url-shortener-backend --format '{{json .Config.Env}}'   # brak DB_PASSWORD w obrazie
docker compose down                           # dane zostają w wolumenie
```
W PowerShell `curl` to alias – używaj `curl.exe` albo `Invoke-WebRequest`.
- Bez `.env` (`mv .env .env.bak`) `docker compose config --quiet` musi zakończyć się błędem o `DB_PASSWORD`.
- `git status` nie pokazuje `.env`.
- Ręcznie: UI pod `http://localhost:8088`, skrócenie linku, kliknięcie krótkiego linku, `429` po przekroczeniu limitu (np. `APP_RATE_LIMIT_REQUESTS=2` w `.env` i `docker compose up -d`).
- Limit per IP za nginx: po `429` z hosta żądanie z innego kontenera w tej samej sieci ma dostać `201` (`docker run --rm --network url-shortener_default curlimages/curl:8.11.1 -s -o /dev/null -w "%{http_code}" -X POST http://frontend/api/urls -H "Content-Type: application/json" -d '{"url":"https://example.com"}'`), a podrobiony `X-Forwarded-For` z hosta nadal `429`. Jeśli inny kontener też dostaje `429`, backend widzi IP nginx – brakuje `SERVER_FORWARD_HEADERS_STRATEGY=native`.
- Przy sprzątaniu testowych linków nie usuwaj wolumenu bez zgody użytkownika.

## Dokumentacja i przepływ
- Stack jest już skonfigurowany (`chore/docker-stack`). Przy zmianach trzymaj w zgodzie: pliki z tabeli „Pliki”, ten skill, README §9/§10 (instrukcja `.env`, „Całość w Dockerze”, tabela zmiennych) i `CLAUDE.md` → „Komendy”. §13 README nadal: „wdrożenie produkcyjne” poza zakresem.
- Bez commita przed review i zgodą użytkownika.
- `docs/architecture.md` (luka #19, opis docker-compose, ADR „Tylko postgres w compose”) – po zmianach uruchom agenta `architect`.
- CI może dodatkowo budować obrazy (`docker compose build`) – to osobna decyzja, nie rób jej przy okazji.
