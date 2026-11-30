---
name: spring-rest-endpoint
description: Konwencje Spring Boot 4 dla URL Shortenera przy pisaniu endpointów REST, serwisów, repozytoriów, DTO, walidacji, konfiguracji i obsługi błędów (ProblemDetail). Używaj przy dodawaniu lub zmianie kodu w backend/src/main/java.
---

# Endpointy REST i warstwy backendu

Pakiet bazowy: `com.example.urlshortener`. Szczegółowy projekt klas jest w `docs/architecture.md` §5. Trzymaj się nazw stamtąd.

## Warstwy
| Pakiet | Co robi | Czego nie robi |
|---|---|---|
| `controller` | mapuje HTTP ↔ DTO, ustawia statusy i nagłówki | nie ma logiki biznesowej, nie woła repozytoriów |
| `service` | logika, reguły (NFR-2/3), transakcje | nie zna `HttpServletRequest`, nie zwraca `ResponseEntity` |
| `repository` | Spring Data JPA, zapytania | nie ma logiki |
| `model` | encje JPA | nie wychodzą poza serwis |
| `dto` | rekordy Javy, kontrakt API | nie zawierają encji |
| `exception` | wyjątki domenowe i `GlobalExceptionHandler` | |
| `config` | `AppProperties`, `WebConfig`, beany | |

## Wzorce
- **Wstrzykiwanie przez konstruktor** (pola `private final`), bez `@Autowired` na polach.
- **DTO jako `record`** z adnotacjami Bean Validation. Mapowanie ręczne: statyczna metoda `from(entity, baseUrl)` w rekordzie odpowiedzi.
- **Kontroler**: `@Valid @RequestBody`. Tworzenie zwraca `ResponseEntity.created(uri).body(dto)`.
- **Konfiguracja**: `@ConfigurationProperties(prefix = "app")` jako rekord (`AppProperties`). Wartości w `application.yml` z placeholderami `${APP_BASE_URL:http://localhost:8080}`. Nic na sztywno w kodzie.
- **Transakcje**:
  - Odczyty: `@Transactional(readOnly = true)`.
  - `resolveForRedirect` (odczyt + `incrementClickCount`): `@Transactional`.
  - Metoda tworząca link (`create`) **nie ma** `@Transactional`. Pętla ponawiania łapie `DataIntegrityViolationException` z `saveAndFlush`, a ten wyjątek oznacza otwartą transakcję jako rollback-only i kolejna próba w tej samej transakcji by się nie udała. Bez adnotacji każdy `saveAndFlush` ma własną transakcję repozytorium (architecture.md, „Strategia generowania kodu”).
- **Licznik kliknięć**: tylko `@Modifying @Query("update ... set clickCount = clickCount + 1 ...")`. Nigdy w Javie „odczytaj → +1 → zapisz”.
- **Daty**: `Instant` wszędzie. Do „teraz” użyj wstrzykiwanego `Clock`, żeby dało się to testować.
- **Logowanie**: SLF4J (`LoggerFactory.getLogger`). Loguj kod i host docelowy, nie pełny URL z parametrami.

## Błędy
- Wyjątki domenowe (`ShortUrlNotFoundException`, `InvalidUrlException`, `CodeGenerationException`, ...) rozszerzają `RuntimeException` i nie znają HTTP.
- `GlobalExceptionHandler` to `@RestControllerAdvice extends ResponseEntityExceptionHandler`. Każdy wyjątek mapuje na `ProblemDetail.forStatusAndDetail(status, detail)` według tabeli w architecture.md §5.
- Pole `detail` jest **po angielsku** (README R-10). Przy `500` podaj ogólny komunikat, a stack trace zapisz tylko w logu.

## Routing
- API pod `/api/**`. Przekierowanie `GET /{code}` ma regex w ścieżce, żeby nie przechwytywać `/favicon.ico`, `/actuator/**` ani `/api/**`.
- `302` + `Location` + `Cache-Control: no-store`.
- `HEAD` nie zwiększa licznika (README R-6). Uwaga: Spring MVC **automatycznie** obsługuje `HEAD` metodą z `@GetMapping`, więc bez dodatkowego kodu `HEAD /{code}` zwiększałby licznik. Dodaj osobny handler `@RequestMapping(value = "/{code:...}", method = RequestMethod.HEAD)` (jawne mapowanie `HEAD` ma pierwszeństwo przed `GET`), który zwraca to samo `302` / `404`, ale woła metodę serwisu tylko do odczytu, bez `incrementClickCount`. Pokryj to testem (patrz `backend-testing`).

## Spring Boot 4: uważaj na
- Startery są podzielone na mniejsze moduły (np. `spring-boot-starter-webmvc`). Nazw nie zgaduj, sprawdź je w `build.gradle`.
- Pakiety niektórych klas i adnotacji (zwłaszcza testowych i Jacksona) różnią się od Boot 3. Gdy import się nie kompiluje, szukaj w zależnościach projektu (`gradlew dependencies`) zamiast przepisywać przykłady z Boot 3.
