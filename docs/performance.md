# Pomiar wydajności: NFR-1

**Wymaganie (README NFR-1):** przekierowanie `GET /{code}` < 50 ms (p95) lokalnie.

**Wynik:** spełnione. p95 = **3,6 ms** przy żądaniach sekwencyjnych i **31,4 ms** przy 10 równoległych klientach (pomiar z 2026-12-02, T-17).

## Metodyka

- Narzędzie: `docs/perf/RedirectLoadTest.java`, mały klient na `java.net.http.HttpClient` uruchamiany bez kompilacji (`java Plik.java`). Nie dodaje zależności do projektu, a w systemie nie było `hey`, `ab`, `oha` ani `k6`.
- Klient **nie śledzi przekierowań** (`HttpClient.Redirect.NEVER`), więc mierzymy tylko czas odpowiedzi `302` naszej aplikacji, a nie strony docelowej. Każda odpowiedź inna niż `302` przerywa pomiar.
- Przebieg: skrypt tworzy jeden link (`POST /api/urls`), wykonuje 1000 żądań rozgrzewki (JIT, pula połączeń Hikari, keep-alive HTTP), potem 2000 mierzonych żądań `GET /{code}`.
- Percentyle liczone metodą nearest-rank z czasów pojedynczych żądań (od wysłania do otrzymania nagłówków i pustego body).
- Actuator wystawia tylko `health`, więc metryka `http.server.requests` nie była dostępna. Ekspozycji celowo nie zmienialiśmy.

## Środowisko

| Element | Wartość |
|---|---|
| CPU | Intel Core i7-14650HX |
| RAM | 16 GB |
| OS | Windows 11 Home |
| JVM (aplikacja i klient) | OpenJDK 27.0.1.1 (kod skompilowany pod Java 21) |
| Aplikacja | `java -jar build/libs/urlshortener-0.0.1-SNAPSHOT.jar --server.port=8081`, `APP_BASE_URL=http://localhost:8081`, profil domyślny (logi tekstowe, poziom INFO) |
| Baza | PostgreSQL 16 w Docker Desktop 29.9.3 (`docker compose up -d postgres`), ta sama maszyna |

## Wyniki

| Przebieg | Współbieżność | Żądania | Przepustowość | p50 | p95 | p99 | max |
|---|---|---|---|---|---|---|---|
| 1 | 1 | 2000 | 365 req/s | 2,55 ms | 3,65 ms | 5,03 ms | 12,63 ms |
| 2 | 1 | 2000 | 406 req/s | 2,30 ms | 3,56 ms | 4,76 ms | 8,39 ms |
| 3 | 10 | 2000 | 867 req/s | 8,34 ms | 31,42 ms | 46,61 ms | 78,05 ms |

## Wnioski

- Pojedyncze przekierowanie to ok. 2,5 ms: jeden `SELECT` po indeksie `uq_short_url_code` i jeden atomowy `UPDATE ... click_count + 1` w jednej transakcji. Do progu 50 ms jest ponad dziesięciokrotny zapas.
- Przy 10 równoległych klientach rośnie ogon (p99 ~47 ms). Wszystkie `UPDATE` dotyczą **tego samego wiersza**, więc czekają na blokadę wiersza w Postgresie. To najgorszy przypadek (jeden „gorący” link). Przy wielu różnych linkach blokady się nie nakładają.
- Optymalizacje (cache, asynchroniczne liczenie kliknięć) nie są potrzebne na etapie MVP.

## Ograniczenia pomiaru

- Klient, aplikacja i baza działały na **tej samej maszynie** i konkurowały o CPU. Brak opóźnień sieci, więc wynik nie przenosi się wprost na wdrożenie.
- Postgres w Docker Desktop na Windows działa w maszynie wirtualnej WSL2, co dokłada narzut względem Linuksa.
- Jeden link w bazie z kilkoma rekordami. Indeks unikalny zachowuje się podobnie przy dużej tabeli, ale tego nie mierzyliśmy.
- Krótki pomiar (kilka sekund), bez długotrwałego obciążenia i bez wpływu GC w dłuższym okresie.

## Jak powtórzyć

```powershell
docker compose up -d postgres
cd backend
.\gradlew.bat bootJar
$env:APP_BASE_URL = "http://localhost:8081"
java -jar build\libs\urlshortener-0.0.1-SNAPSHOT.jar --server.port=8081
# w drugim oknie, w katalogu głównym repo:
java docs\perf\RedirectLoadTest.java http://localhost:8081 2000 1000 1
java docs\perf\RedirectLoadTest.java http://localhost:8081 2000 1000 10
```
Argumenty: adres bazowy, liczba mierzonych żądań, liczba żądań rozgrzewki, współbieżność. Skrypt tworzy w bazie jeden link przy każdym uruchomieniu.
