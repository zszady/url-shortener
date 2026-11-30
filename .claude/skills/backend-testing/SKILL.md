---
name: backend-testing
description: Jak pisać i uruchamiać testy backendu URL Shortenera (JUnit 5, Mockito, @WebMvcTest, @DataJpaTest, Testcontainers z PostgreSQL, JaCoCo). Używaj przy dodawaniu testów, naprawianiu czerwonych testów i sprawdzaniu pokrycia.
---

# Testy backendu

## Piramida (co gdzie testujemy)
| Poziom | Narzędzie | Do czego |
|---|---|---|
| Jednostkowe | JUnit 5 + Mockito (`@ExtendWith(MockitoExtension.class)`) | logika serwisu, generator kodów, walidator URL. Szybkie, bez Springa. |
| Wycinek web | `@WebMvcTest(Controller.class)` + `MockMvc` + mock serwisu (`@MockitoBean`) | statusy, nagłówki, JSON, walidacja, ProblemDetail, routing |
| Wycinek JPA | `@DataJpaTest` + Testcontainers, z `@AutoConfigureTestDatabase(replace = NONE)` | zapytania repozytorium, constrainty, `incrementClickCount` |
| Integracyjne | `@SpringBootTest(webEnvironment = RANDOM_PORT)` + Testcontainers | pełny przepływ HTTP → baza |

**Nigdy H2.** Zawsze prawdziwy PostgreSQL przez Testcontainers, żeby testować te same migracje Liquibase co w aplikacji.

## Testcontainers
- Jeden wspólny kontener: klasa konfiguracyjna testów z beanem `PostgreSQLContainer` i adnotacją `@ServiceConnection`, importowana przez `@Import`. Wygeneruj ją ze start.spring.io albo wzoruj się na tej, która już jest w repo.
- Wymaga działającego Dockera. Jeśli test pada z błędem „Could not find a valid Docker environment”, zgłoś to, nie obchodź.
- Nazwy artefaktów i pakietów Testcontainers (wersja 2.x zmieniła część z nich) sprawdź w `build.gradle`.

## Konwencje
- Nazwy klas: `XxxTest` (jednostkowe/wycinki), `XxxIntegrationTest` (pełny kontekst).
- Nazwy metod opisują zachowanie, np. `shouldReturn404WhenCodeDoesNotExist`. Struktura given / when / then.
- Asercje: AssertJ (`assertThat`). Dla JSON w MockMvc: `jsonPath`.
- Przypadki brzegowe przez `@ParameterizedTest` + `@ValueSource` / `@CsvSource` (np. lista złych URL-i z DoD T-08).
- Losowość i czas: wstrzykuj `CodeGenerator` i `Clock`, w testach podstawiaj deterministyczne wersje.
- Test współbieżności licznika: `ExecutorService` + `CountDownLatch`, N równoległych `GET`, potem asercja `click_count == N`.
- Testy integracyjne muszą być od siebie niezależne: czyść tabelę w `@BeforeEach` (`repository.deleteAll()`) albo używaj unikalnych danych.

## Uruchamianie (katalog `backend/`)
```
gradlew test                               # wszystkie testy
gradlew test --tests "*ShortUrlServiceTest" # jedna klasa
gradlew build                              # testy + pełny build
```
Na Windows w PowerShell: `.\gradlew.bat`. Raport HTML: `backend/build/reports/tests/test/index.html`.

## Pokrycie (NFR-10)
Pakiet `service` musi mieć ≥ 80%. Gdy JaCoCo jest skonfigurowany: `gradlew jacocoTestReport`, raport w `build/reports/jacoco/`. Jeśli JaCoCo jeszcze nie ma, nie dodawaj go poza zadaniem, które to przewiduje. Napisz o tym w raporcie.
