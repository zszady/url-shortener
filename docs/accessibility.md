# Przegląd dostępności (Lighthouse)

DoD T-17: „Lighthouse Accessibility bez krytycznych uwag”. Przegląd wymaga przeglądarki, więc wykonuje go właściciel projektu.

## Scenariusz (Windows, PowerShell 5.1)

```powershell
docker compose up -d postgres
cd backend
.\gradlew.bat bootRun            # okno 1, backend na :8080

cd frontend                      # okno 2
npm install
npm run dev                      # http://localhost:5173 (proxy /api -> :8080)
```
`npm run dev` jest prostszy niż `npm run build` + `npm run preview`, bo proxy `/api` jest skonfigurowane dla serwera deweloperskiego. Lighthouse ocenia dostępność tak samo w obu trybach.

1. Otwórz `http://localhost:5173` w Chrome w oknie incognito (rozszerzenia nie zaburzą wyniku).
2. F12 → zakładka **Lighthouse** → Mode: *Navigation*, Device: *Mobile* i osobno *Desktop*, Categories: tylko **Accessibility** → *Analyze page load*.
3. Skróć dowolny link (np. `https://example.com`), żeby pojawiła się karta wyniku, i uruchom Lighthouse w trybie **Snapshot** (ocenia stan po interakcji: przycisk „Kopiuj”, „Odśwież”, komunikaty).
4. Sprawdź ręcznie klawiaturę: Tab przechodzi przez pole, „Skróć”, link, „Kopiuj”, „Odśwież”; Enter w polu wysyła formularz.
5. Opcjonalnie: rozszerzenie axe DevTools → *Scan all of my page*.

## Wynik

| Data | Tryb | Wynik Accessibility | Uwagi krytyczne / poważne | Decyzja |
|---|---|---|---|---|
| 2026-12-02 | Lighthouse Accessibility (wynik zgłoszony przez właściciela projektu) | 100 | brak | Zaakceptowane – DoD T-17 spełnione |

Za „bez krytycznych uwag” przyjmujemy: brak błędów kontrastu, etykiet pól, nazw przycisków i linków oraz atrybutu `lang`. Znalezione problemy zapisz jako osobne zadanie frontendowe.
