# Przegląd bezpieczeństwa MVP

Przegląd według checklisty z `docs/architecture.md` §9, wykonany w T-17 (2026-12-02). Każdy punkt sprawdzony w kodzie i/lub na działającej aplikacji (`java -jar ... --server.port=8081`, Postgres z docker-compose).

| Punkt (§9) | Status | Dowód |
|---|---|---|
| NFR-2 schematy | OK | `ValidUrlValidator` (parsowanie `URI`, biała lista `http`/`https`, wymagany host) + parametryzowany `ValidUrlValidatorTest`. Na żywo `POST /api/urls` z `javascript:alert(1)`, `data:text/html,x`, `file:///etc/passwd`, `ftp://a.b` i adresem względnym zwraca `400`. |
| NFR-3 pętle | OK | `UrlPolicy`: porównanie hosta bez względu na wielkość liter, dla `localhost`/`127.0.0.1`/`[::1]` także port; `UrlPolicyTest`. Na żywo `http://localhost:8081/abc` przy `APP_BASE_URL=http://localhost:8081` → `400` „The URL must not point to this service”. Opcjonalnej listy `app.blocked-hosts` nie ma (w §9 oznaczona jako opcjonalna). |
| CORS (NFR-5) | OK | `WebConfig`: mapowanie tylko `/api/**`, originy z `app.cors.allowed-origins` (`APP_CORS_ALLOWED_ORIGINS`), metody `GET`, `POST`, `allowCredentials(false)`, bez `*`. Na żywo preflight z `Origin: http://localhost:5173` → `200` z `Access-Control-Allow-Origin: http://localhost:5173`; z `Origin: http://evil.example` → `403` bez nagłówków CORS. |
| Rate limiting (NFR-4) | Poza MVP | Zaplanowane w T-21. Brak limitu tworzenia linków to świadome ryzyko MVP. |
| Open redirect / phishing | Akceptowane ryzyko (by design); ograniczy je rate limiting NFR-4 (T-21) | Kody losowe z `SecureRandom` (`RandomBase62CodeGenerator`), więc nie da się ich przewidzieć; blokada schematów i pętli jak wyżej. Brak listy zablokowanych domen i Safe Browsing: zgodnie z §9 poza MVP. |
| Wyciek danych | OK | `GlobalExceptionHandler`: `500` zwraca ogólne „An unexpected error occurred”, stack trace tylko w logu (test w `ShortUrlApiControllerTest`). Logi zawierają tylko `code` i `targetHost`: link z `?token=SECRET` nie pojawił się w logu aplikacji (0 wystąpień), a ostrzeżenia walidacji logują tylko nazwy pól i kody constraintów. |
| SQL injection | OK | Tylko metody Spring Data i jeden parametryzowany JPQL (`ShortUrlRepository.incrementClickCount`, `:code` + `@Param`). Brak sklejania SQL. Kod w ścieżce przekierowania jest dodatkowo ograniczony regexem `[a-zA-Z0-9_-]{3,30}`. |
| Sekrety | OK | `application.yml` ma tylko placeholdery `${DB_PASSWORD:postgres}` z lokalnymi wartościami z README. `.env` i `.env.*` są w `.gitignore`, `git ls-files` nie pokazuje żadnego pliku `.env`. |
| Actuator | OK | `management.endpoints.web.exposure.include: health`, `show-details: never`. Na żywo `/actuator/health` → `{"status":"UP"}` bez szczegółów bazy, `/actuator/env` → `404`. |

## Uwagi i propozycje (bez zmian w kodzie w T-17)

1. **ProblemDetail bez `type` i `instance`.** Odpowiedzi błędów zawierają `title`, `status`, `detail` (i `errors` przy walidacji), ale bez `instance`. To nie jest problem bezpieczeństwa; README zostało poprawione, żeby opisywało faktyczny format. Jeśli `instance` jest potrzebne, można je ustawić w `GlobalExceptionHandler` (osobne zadanie).
2. **`HEAD /api/urls/{code}` i inne metody poza CORS** nie są problemem: CORS dotyczy przeglądarek, a API nie używa ciasteczek ani uwierzytelniania.
3. **Brak nagłówków bezpieczeństwa** (`X-Content-Type-Options`, CSP) w odpowiedziach backendu. API zwraca tylko JSON i `302`, więc ryzyko jest niskie. Warto do nich wrócić przy wdrożeniu produkcyjnym (poza zakresem, README §13).
