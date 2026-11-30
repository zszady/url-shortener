---
name: frontend-task
description: Przepływ realizacji jednego zadania frontendowego z docs/plan.md (np. T-04, T-12, T-13, T-14, T-20) od brancha po raport z Definition of Done. Używaj, gdy użytkownik prosi o zrobienie zadania frontendowego T-xx, kolejnego zadania z M2 albo funkcji interfejsu URL Shortenera (formularz, wynik, kopiowanie, statystyki, lista ostatnich linków).
argument-hint: "[T-xx]"
---

# Realizacja zadania frontendowego

Zadanie: `$ARGUMENTS`. Jeśli nie podano numeru, weź pierwsze zadanie frontendowe w `docs/plan.md`, które ma nieodhaczone checkboxy i spełnione zależności.

## 1. Przygotowanie
1. Przeczytaj opis zadania w `docs/plan.md`: kroki, pliki, Definition of Done, testy, zależności.
2. Sprawdź, czy zadania, od których zależy, są zrobione. Patrz na kod w `frontend/` (i w `backend/`, gdy zadanie korzysta z API), a nie tylko na checkboxy. Jeśli brakuje backendu, a kontrakt w README §5 jest ustalony, możesz pracować na mockach `fetch` (`docs/plan.md`, „Wskazówka”). Napisz o tym w raporcie.
3. Przeczytaj README §5 (kontrakt API), §7 (frontend), „Rozstrzygnięcia” oraz `docs/architecture.md` §8.
4. Sprawdź `git branch --show-current` i `git status`:
   - **Jesteś już na branchu tego zadania**: zostań na nim i kontynuuj zaczętą pracę.
   - **Jesteś na innym branchu albo na `main`**, a stan jest czysty: `git switch main && git pull --ff-only && git switch -c <branch z planu>`. Jeśli branch już istnieje, przełącz się na niego.
   - **Są niezacommitowane zmiany niezwiązane z zadaniem**: zatrzymaj się i zapytaj, co z nimi zrobić.
5. Jeśli `frontend/node_modules` nie istnieje, uruchom `npm install` w `frontend/`.

## 2. Implementacja
- Pracuj małymi krokami: test opisujący zachowanie, potem kod, potem `npm test`.
- Trzymaj się zakresu zadania. Rzeczy spoza zakresu zapisz jako uwagi w raporcie.
- Wzorce znajdziesz w skillach: `react-frontend` (struktura, klient API, stan, błędy, dostępność, CSS) i `frontend-testing` (Vitest, RTL, mocki).
- Nowa zależność npm tylko wtedy, gdy wymaga jej plan (np. T-04). Instaluj przez `npm install` (a nie przez ręczną edycję `package.json`), żeby `package-lock.json` się zgadzał. Dev-zależności z `-D`.

### Szkielet (T-04)
`npm create vite@latest` może zadawać pytania interaktywne. Przed uruchomieniem sprawdź dostępne flagi (`npm create vite@latest -- --help`) i podaj szablon `react-ts` oraz nazwę katalogu w argumentach. Jeśli narzędzie zaproponuje instalację i start serwera, nie startuj serwera dev, bo zablokuje terminal. Po wygenerowaniu usuń demo (licznik, logotypy, `App.css` z szablonu), skonfiguruj proxy i testy według `react-frontend` i `frontend-testing`.

## 3. Weryfikacja
W katalogu `frontend/`:
```
npm test            # w trakcie pracy (vitest run)
npm run lint        # ESLint bez błędów i ostrzeżeń dotyczących twojego kodu
npm run build       # tsc + vite build, musi przejść
```
Wszystkie trzy muszą być zielone. Podaj liczbę testów.

Przejdź po Definition of Done punkt po punkcie. Punkty ręczne (wygląd na telefonie, obsługa klawiaturą, pełny przepływ z backendem) opisz jako krótki scenariusz do sprawdzenia przez użytkownika. Nie odhaczaj ich, jeśli ich nie sprawdziłeś.

## 4. Zakończenie
1. W `docs/plan.md` odhacz (`- [x]`) tylko te punkty DoD, które faktycznie sprawdziłeś.
2. **Nie commituj i nie pushuj**, chyba że użytkownik wprost o to poprosił. Przed commitem zmiany przechodzą code review (krok 5). Zaproponuj treść commita w stylu `feat: ...` / `chore: ...`.
3. Raport (po polsku, krótko). Recenzent korzysta z niego jako punktu wyjścia:
   - numer zadania, branch i pełna lista zmienionych plików,
   - co zostało zrobione,
   - wynik `lint` / `test` / `build` (liczba testów),
   - status każdego punktu DoD: zrobione / do sprawdzenia ręcznie (z gotowym scenariuszem) / niesprawdzone i dlaczego,
   - 1–3 rzeczy, których warto się nauczyć (z sekcji „Do nauki” w planie),
   - proponowana wiadomość commita i opis PR.

## 5. Code review
Po raporcie zmiany przegląda agent `code-reviewer`. Uruchamia go sesja główna, bo subagent nie może wywołać innego subagenta. Na raport z uwagami R1, R2, … odpowiedz zgodnie z sekcją „Odpowiedź na code review” w definicji agenta `frontend-developer`. Potem ponownie uruchom lint, testy i build.
