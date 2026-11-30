---
name: backend-testing
description: Jak pisać i uruchamiać testy backendu URL Shortenera (JUnit 5, Mockito, @WebMvcTest, @DataJpaTest, Testcontainers z PostgreSQL, JaCoCo). Używaj przy dodawaniu testów, naprawianiu czerwonych testów i sprawdzaniu pokrycia. Także gdy „testy nie przechodzą”, `gradlew test`/`build` jest czerwony, Testcontainers lub Docker zgłasza błąd albo import adnotacji testowej się nie kompiluje.
---

# Testy backendu

## Piramida (co gdzie testujemy)
| Poziom | Narzędzie | Do czego |
|---|---|---|
| Jednostkowe | JUnit 5 + Mockito (`@ExtendWith(MockitoExtension.class)`) | logika serwisu, generator kodów, walidator URL. Szybkie, bez Springa. |
| Wycinek web | `@WebMvcTest(Controller.class)` + `MockMvc` + mock serwisu (`@MockitoBean`) | statusy, nagłówki, JSON, walidacja, ProblemDetail, routing |
| Wycinek JPA | `@DataJpaTest` + Testcontainers (`@ServiceConnection`) | zapytania repozytorium, constrainty, `incrementClickCount` |
| Integracyjne | `@SpringBootTest(webEnvironment = RANDOM_PORT)` + Testcontainers | pełny przepływ HTTP → baza |

**Nigdy H2.** Zawsze prawdziwy PostgreSQL przez Testcontainers, żeby testować te same migracje Liquibase co w aplikacji.

## Testcontainers
- Jeden wspólny kontener: klasa konfiguracyjna testów z beanem `PostgreSQLContainer` i adnotacją `@ServiceConnection`, importowana przez `@Import`. Wygeneruj ją ze start.spring.io albo wzoruj się na tej, która już jest w repo.
- Wymaga działającego Dockera. Jeśli test pada z błędem „Could not find a valid Docker environment”, zgłoś to, nie obchodź.
- Nazwy artefaktów i pakietów Testcontainers (wersja 2.x zmieniła część z nich) sprawdź w `build.gradle`. Orientacyjnie w 2.x: artefakt `org.testcontainers:testcontainers-postgresql`, klasa `org.testcontainers.postgresql.PostgreSQLContainer` (bez parametru generycznego).

## Spring Boot 4: importy testowe
Adnotacje wycinków przeniesiono do modułów odpowiadających starterom, więc importy z Boot 3 się nie skompilują. Orientacyjnie:
- `@WebMvcTest` → `org.springframework.boot.webmvc.test.autoconfigure`
- `@DataJpaTest` → `org.springframework.boot.data.jpa.test.autoconfigure`
- `@AutoConfigureTestDatabase` → `org.springframework.boot.jdbc.test.autoconfigure`
- `@MockitoBean` → `org.springframework.test.context.bean.override.mockito` (z Spring Framework, nie z Boota; stary `@MockBean` usunięto)

Wymagają testowych starterów (np. `spring-boot-starter-webmvc-test`, `spring-boot-starter-data-jpa-test`). Gdy import się nie kompiluje, sprawdź `build.gradle` i `gradlew dependencies`, zanim cokolwiek dodasz.

Przy `@ServiceConnection` nie trzeba `@AutoConfigureTestDatabase(replace = NONE)`. Od Boot 3.4 domyślnie podmieniana jest tylko baza wbudowana, a nie ta z Testcontainers.

## Konwencje
- Nazwy klas: `XxxTest` (jednostkowe/wycinki), `XxxIntegrationTest` (pełny kontekst).
- Nazwy metod opisują zachowanie, np. `shouldReturn404WhenCodeDoesNotExist`. Struktura given / when / then.
- Asercje: AssertJ (`assertThat`). Dla JSON w MockMvc: `jsonPath`.
- Przypadki brzegowe przez `@ParameterizedTest` + `@ValueSource` / `@CsvSource` (np. lista złych URL-i z DoD T-08).
- Losowość i czas: wstrzykuj `CodeGenerator` i `Clock`, w testach podstawiaj deterministyczne wersje.
- Test współbieżności licznika: `ExecutorService` + `CountDownLatch`, N równoległych `GET`, potem asercja `click_count == N`.
- Test `HEAD` (R-6): `HEAD /{code}` zwraca `302` z `Location`, a `click_count` się nie zmienia. Bez tego testu łatwo nie zauważyć, że Spring obsłużył `HEAD` handlerem `GET`.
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
