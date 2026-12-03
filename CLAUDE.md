# CLAUDE.md

Instrukcje dla Claude Code w tym repozytorium. Projekt: **URL Shortener**, czyli nauka full-stacku (React + Spring Boot + PostgreSQL).

## Gdzie czego szukać
- `README.md` – wymagania: FR, NFR, API i model danych. Sekcja „Rozstrzygnięcia” jest wiążąca.
- `docs/architecture.md` – architektura i decyzje projektowe.
- `docs/plan.md` – zadania T-01…T-21 z Definition of Done. Po skończeniu zadania odhacz jego checkboxy.
- `.claude/agents/architect.md` – agent do analizy wymagań i aktualizacji architektury oraz planu.
- `.claude/agents/backend-developer.md` – agent realizujący zadania backendowe z planu. Zadania backendu deleguj do niego.
- `.claude/agents/frontend-developer.md` – agent realizujący zadania frontendowe z planu (T-04, T-12…T-14, T-20). Zadania frontendu deleguj do niego.
- `.claude/agents/code-reviewer.md` – agent do review zmian (backend i frontend) przed commitem. Tylko czyta i raportuje, niczego nie poprawia.
- `.claude/skills/` – skille backendu: `backend-task` (przepływ zadania, wywołanie `/backend-task T-06`), `spring-rest-endpoint`, `liquibase-changeset`, `jpa-hibernate`, `backend-testing`. Skille frontendu: `frontend-task` (`/frontend-task T-12`), `react-frontend`, `frontend-testing`. Docker: `docker-stack` (Dockerfile, nginx, docker-compose całego stacku, sekrety w `.env`).

## Stack
- Backend: Java 21, Spring Boot 4.x, Gradle (**Groovy DSL**) z wrapperem, katalog `backend/`.
- Frontend: React 18+, TypeScript, Vite, npm, katalog `frontend/`.
- Node.js: wersja z `frontend/.nvmrc` (zakres w `engines.node` w `frontend/package.json`).
- Baza: PostgreSQL 16 w Dockerze, migracje **Liquibase (YAML)**.
- Testy: JUnit 5, Spring Boot Test, Testcontainers, Vitest i React Testing Library.
- Pakiet bazowy Javy: `pl.zsz.urlshortener`.

## Komendy
```bash
cp .env.example .env                   # raz: uzupełnij DB_USER i DB_PASSWORD (nie commitujemy .env)
docker compose up -d --build           # całość w Dockerze: http://localhost:8088
docker compose up -d postgres          # tylko baza (tryb dev)
cd backend && ./gradlew bootRun        # backend na :8080
cd backend && ./gradlew test           # testy backendu (Testcontainers wymaga Dockera)
cd backend && ./gradlew build          # pełny build z testami
cd frontend && npm install && npm run dev   # frontend na :5173
cd frontend && npm test                # testy frontendu
cd frontend && npm run lint && npm run build
```
Na Windows w PowerShell zamiast `./gradlew` używaj `.\gradlew.bat`.

## Twarde zasady
- **Tylko Java.** Żadnego Kotlina, także w skryptach builda: `build.gradle`, nie `build.gradle.kts`.
- **Schemat bazy tworzy wyłącznie Liquibase.** Każda zmiana to nowy changeset w `backend/src/main/resources/db/changelog/changes/` z kolejnym prefiksem (`002-...`). Wdrożonych changesetów nie edytujemy. Każdy changeset ma `id`, `author` i, gdy się da, `rollback`.
- `spring.jpa.hibernate.ddl-auto=validate`, nigdy `update` ani `create`.
- Warstwy: `controller → service → repository`. Kontrolery nie dotykają repozytoriów.
- DTO (rekordy Javy w pakiecie `dto`) są oddzielone od encji JPA (pakiet `model`). Encji nie zwracamy z API.
- Błędy zwracamy jako `ProblemDetail` (RFC 7807) z jednego `@RestControllerAdvice` w pakiecie `exception`. Komunikaty `detail` piszemy po angielsku.
- Konfiguracja (DB, `APP_BASE_URL`, CORS) idzie przez zmienne środowiskowe i `application.yml`, nigdy na sztywno w kodzie. Nie commitujemy sekretów ani plików `.env`.
- Licznik kliknięć zwiększamy atomowym `UPDATE ... SET click_count = click_count + 1`.
- Daty w API mają typ `Instant` i format ISO-8601 UTC.

## Workflow
- Pracujemy na branchach `feat/...`, `fix/...`, `chore/...`, `test/...`, `docs/...`. Nie commitujemy bezpośrednio do `main`.
- Merge do `main` tylko przez PR z zielonym CI.
- Nowa logika powstaje razem z testami. Serwis ma mieć ≥ 80% pokrycia (NFR-10). Testy integracyjne używają Testcontainers, a nie H2.
- Przed oddaniem pracy uruchom `./gradlew build` i/lub `npm run lint && npm test` i podaj wynik.

## Przepływ zadania (implementacja → review → commit)
Subagent nie może wywołać innego subagenta, dlatego pętlę prowadzi sesja główna. Deweloper to `backend-developer` (skill `backend-task`) albo `frontend-developer` (skill `frontend-task`), zależnie od zadania:
1. Deweloper realizuje zadanie i zwraca raport. Nie commituje.
2. `code-reviewer` dostaje numer zadania i raport z punktu 1, przegląda zmiany względem `main` i zwraca uwagi R1, R2, … z werdyktem.
3. Jeśli werdykt to `DO POPRAWY`: przekaż raport review **temu samemu** deweloperowi (przez SendMessage, żeby zachował kontekst). Agent odnosi się do każdej uwagi: poprawia, odrzuca z uzasadnieniem albo oddaje do decyzji użytkownika.
4. Gdy były poprawki uwag BLOKUJĄCYCH, uruchom `code-reviewer` jeszcze raz z poprzednim raportem i odpowiedzią dewelopera. Najwyżej 2 rundy. Potem nierozstrzygnięte sprawy idą do użytkownika.
5. Pokaż użytkownikowi podsumowanie: uwagi, decyzje, wynik builda. Commit dopiero po jego zgodzie.
- Zmiana wymagań oznacza aktualizację `README.md`. Potem warto uruchomić agenta `architect`, żeby odświeżył `docs/`.

## Styl współpracy
Właściciel projektu dopiero się uczy. Wyjaśniaj krótko **dlaczego** robisz coś w dany sposób. Preferuj proste rozwiązania zamiast „enterprise” (bez Redisa, Kafki i mikroserwisów, dopóki wymagania tego nie żądają).
