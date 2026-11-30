---
name: liquibase-changeset
description: Zasady i szablon tworzenia zmian schematu bazy PostgreSQL przez Liquibase (YAML) w projekcie URL Shortener. Używaj przy każdej zmianie tabel, kolumn, indeksów i constraintów oraz przy dopasowywaniu encji JPA do schematu.
---

# Zmiany schematu bazy (Liquibase YAML)

## Zasady (nie do złamania)
- Schemat tworzy **wyłącznie Liquibase**. Hibernate ma `spring.jpa.hibernate.ddl-auto=validate`.
- Każda zmiana to **nowy plik** w `backend/src/main/resources/db/changelog/changes/`, z prefiksem kolejnego numeru: `001-create-short-url.yaml`, `002-add-xxx.yaml`.
- **Nigdy nie edytuj** changesetu, który był już uruchomiony (na `main` albo w czyjejś bazie). Liquibase zapisuje sumę kontrolną i aplikacja nie wystartuje. Popraw błąd kolejnym changesetem.
- Każdy changeset ma `id` (taki sam jak nazwa pliku bez `.yaml`), `author` i sekcję `rollback`, chyba że Liquibase generuje rollback sam (np. `createTable`, `addColumn`).
- Nazywaj constrainty i indeksy jawnie: `pk_<tabela>`, `uq_<tabela>_<kolumna>`, `fk_<tabela>_<tabela_docelowa>`, `idx_<tabela>_<kolumna>`.
- Daty przechowuj jako `TIMESTAMP WITH TIME ZONE`, a w encji mapuj je na `Instant`.

## Changelog główny
`db/changelog/db.changelog-master.yaml` dołącza pliki z `changes/`. Sprawdź w repo, czy używa `includeAll`, czy listy `include`. Jeśli `include`, dopisz nowy plik na końcu listy.

## Szablon
```yaml
databaseChangeLog:
  - changeSet:
      id: 002-add-example-column
      author: <login z git config user.name lub z istniejących changesetów>
      changes:
        - addColumn:
            tableName: short_url
            columns:
              - column:
                  name: example
                  type: VARCHAR(100)
      rollback:
        - dropColumn:
            tableName: short_url
            columnName: example
```

## Encja JPA w parze ze schematem
- `@Id @GeneratedValue(strategy = GenerationType.IDENTITY)` dla `BIGINT` z `autoIncrement`.
- `@Column(nullable = false, length = ...)` zgodnie ze schematem. Hibernate przy `validate` sprawdza typy i istnienie kolumn.
- Wartości domyślne z bazy (`now()`, `0`) ustawiaj też w Javie (np. w konstruktorze / fabryce), bo Hibernate po `INSERT` nie odczytuje ich sam.

## Weryfikacja
- Aplikacja albo test integracyjny startuje bez błędów walidacji schematu.
- W tabeli `databasechangelog` pojawia się nowy `id`.
- Przy zmianie lokalnie popsutej bazy: `docker compose down -v` (usuwa dane) i ponowny start.
