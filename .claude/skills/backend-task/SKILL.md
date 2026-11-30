---
name: backend-task
description: Przepływ realizacji jednego zadania backendowego z docs/plan.md (np. T-06) od brancha po raport z Definition of Done. Używaj, gdy użytkownik prosi o zrobienie zadania T-xx, kolejnego zadania z planu albo funkcji backendu URL Shortenera.
argument-hint: "[T-xx]"
---

# Realizacja zadania backendowego

Zadanie: `$ARGUMENTS`. Jeśli nie podano numeru, weź pierwsze zadanie backendowe w `docs/plan.md`, które ma nieodhaczone checkboxy i spełnione zależności.

## 1. Przygotowanie
1. Przeczytaj opis zadania w `docs/plan.md`: kroki, pliki, Definition of Done, testy, zależności.
2. Sprawdź, czy zadania, od których zależy, są zrobione. Patrz na kod w `backend/`, a nie tylko na checkboxy. Jeśli nie są, zatrzymaj się i powiedz, czego brakuje.
3. Przeczytaj odpowiednie fragmenty `README.md` (FR/NFR, sekcja „Rozstrzygnięcia”) i `docs/architecture.md` §5–§7.
4. Sprawdź `git branch --show-current` i `git status`:
   - **Jesteś już na branchu tego zadania** (nazwa z planu): zostań na nim. Zmiany w plikach należących do zadania (lista „Pliki” w planie) to zaczęta praca. Kontynuuj ją, nie nadpisuj.
   - **Jesteś na innym branchu albo na `main`**, a `git status` jest czysty: przełącz się na aktualny `main` i utwórz branch z planu (`git switch main && git pull --ff-only && git switch -c <branch>`). Jeśli branch o tej nazwie już istnieje, przełącz się na niego (`git switch <branch>`) zamiast tworzyć nowy.
   - **Są niezacommitowane zmiany niezwiązane z zadaniem**: zatrzymaj się i zapytaj, co z nimi zrobić. Nie przenoś cudzych zmian na nowy branch po cichu.

## 2. Implementacja
- Pracuj małymi krokami: najpierw test, który opisuje zachowanie, potem kod, potem uruchomienie testów.
- Trzymaj się zakresu zadania. Rzeczy spoza zakresu zapisz jako uwagi w raporcie, nie implementuj ich.
- Wzorce znajdziesz w skillach: `spring-rest-endpoint` (warstwy, DTO, błędy), `liquibase-changeset` (schemat bazy), `jpa-hibernate` (encje, repozytoria, N+1), `backend-testing` (testy).
- Nie zgaduj nazw artefaktów ani pakietów Spring Boot 4 / Testcontainers. Sprawdź je w `build.gradle` i w istniejącym kodzie. Jeśli zależności brakuje, dodaj ją i napisz w raporcie dlaczego.

## 3. Weryfikacja
Uruchom w katalogu `backend/` (Windows: `.\gradlew.bat`, inaczej `./gradlew`):
```
gradlew test     # w trakcie pracy
gradlew build    # na koniec, musi być zielone
```
Testcontainers wymaga działającego Dockera. Jeśli Docker nie działa, powiedz to wprost i nie udawaj, że testy przeszły.

Przejdź po Definition of Done punkt po punkcie. Kroki ręczne (np. `curl`) wykonaj, jeśli aplikacja da się uruchomić, albo podaj gotową komendę do wykonania.

## 4. Zakończenie
1. W `docs/plan.md` odhacz (`- [x]`) tylko te punkty DoD, które faktycznie sprawdziłeś.
2. **Nie commituj i nie pushuj**, chyba że użytkownik wprost o to poprosił. Przed commitem zmiany przechodzą code review (krok 5). Zaproponuj treść commita w stylu `feat: ...` / `chore: ...`.
3. Raport (po polsku, krótko). Recenzent korzysta z niego jako punktu wyjścia:
   - numer zadania, branch i pełna lista zmienionych plików,
   - co zostało zrobione,
   - wynik testów (liczba testów, zielone/czerwone),
   - status każdego punktu DoD: zrobione / niesprawdzone i dlaczego,
   - 1–3 rzeczy, których warto się nauczyć przy tym zadaniu (z sekcji „Do nauki” w planie),
   - proponowana wiadomość commita i opis PR.

## 5. Code review
Po raporcie zmiany przegląda agent `code-reviewer`. Uruchamia go sesja główna, bo subagent nie może wywołać innego subagenta. Gdy dostaniesz raport z uwagami R1, R2, …, odpowiedz na każdą zgodnie z sekcją „Odpowiedź na code review” w definicji agenta `backend-developer`: poprawione / odrzucone z uzasadnieniem / do decyzji użytkownika. Potem ponownie uruchom `gradlew build`. Dopiero zatwierdzone review (albo decyzja użytkownika) oznacza gotowość do commita.
