---
name: jpa-hibernate
description: Dobre praktyki i pułapki JPA / Hibernate / Spring Data JPA w URL Shortenerze. Dotyczy encji, repozytoriów, zapytań, transakcji, kontekstu persystencji, problemu N+1, LazyInitializationException, @Modifying, equals/hashCode i testów @DataJpaTest. Używaj przy każdym pisaniu lub zmianie encji (pakiet model), repozytoriów, metod serwisu, które czytają lub zapisują dane, przy relacjach między encjami, wolnych zapytaniach i przy review kodu dotykającego bazy. Także gdy pojawia się LazyInitializationException, „za dużo zapytań SQL”, nieaktualne dane po UPDATE albo test JPA, który dziwnie przechodzi lub pada.
---

# JPA i Hibernate: dobre praktyki i pułapki

Spring Data JPA ukrywa dużo SQL-a. To wygodne, dopóki nie przestaje działać: zapytań robi się za dużo, dane są nieaktualne albo coś wybucha poza transakcją. Ten skill opisuje, na co uważać. Mapowanie kolumn i zgodność ze schematem Liquibase opisuje `liquibase-changeset`, a warstwy i transakcje w serwisie `spring-rest-endpoint`.

Stan projektu: na razie jest jedna tabela `short_url` bez relacji. Sekcje o relacjach i N+1 staną się ważne przy pierwszej relacji (np. `click_event` z `docs/architecture.md` §13). Stosuj je od razu, gdy taka relacja się pojawi.

## 1. Encja
- **Encja to zwykła klasa, nie `record`.** Hibernate potrzebuje konstruktora bez argumentów (może być `protected`) i nie-`final` klasy, żeby tworzyć proxy. Rekordy są dobre na DTO i projekcje, nie na encje.
- **Bez publicznych setterów do wszystkiego.** Tworzenie przez konstruktor lub fabrykę (`ShortUrl.create(code, originalUrl, clock)`), zmiany przez metody o znaczeniu domenowym. Pola, których nie wolno zmieniać (`code`, `createdAt`), oznacz `@Column(updatable = false)`. Dzięki temu encja nie przyjmie niepoprawnego stanu.
- **`equals`/`hashCode`.** Domyślne (tożsamość obiektu) są bezpieczne. Jeśli ich potrzebujesz, oprzyj je na niezmiennym kluczu biznesowym: dla `ShortUrl` to `code` (unikalny, ustawiany przy tworzeniu). **Nie** opieraj ich na `id` z `IDENTITY`: przed zapisem `id == null`, więc obiekt zmieniłby hash po `save()` i „zgubił się” w `HashSet`. Nie porównuj `getClass()`, bo Hibernate podstawia proxy. Użyj `instanceof`.
- **`toString` bez pól leniwych i relacji.** Inaczej logowanie encji odpali dodatkowe zapytania albo `LazyInitializationException`.
- **Enumy**: `@Enumerated(EnumType.STRING)`, nigdy `ORDINAL`. Dodanie wartości w środku enuma po cichu zmieniłoby znaczenie danych w bazie.
- **Czas**: `Instant` ↔ `TIMESTAMP WITH TIME ZONE`. Bez `java.util.Date` i `LocalDateTime` (traci strefę).
- **`@GeneratedValue(strategy = IDENTITY)`** pasuje do schematu, ale wyłącza batchowanie `INSERT`-ów w Hibernate. Przy pojedynczych zapisach to bez znaczenia, więc zostajemy przy tym.

## 2. Relacje (gdy się pojawią)
- **Każde `@ManyToOne` i `@OneToOne` oznacz `fetch = FetchType.LAZY`.** Domyślnie są `EAGER` i to najczęstsze źródło N+1 oraz ukrytych JOIN-ów. Kolekcje (`@OneToMany`, `@ManyToMany`) są domyślnie `LAZY` i tak zostają.
- **Nigdy nie „naprawiaj” `LazyInitializationException` przez `EAGER`** ani przez `hibernate.enable_lazy_load_no_trans`. To ukrywa problem i generuje zapytania przy każdym odczycie. Naprawa: pobierz potrzebne dane w zapytaniu (§3) i zmapuj na DTO w transakcji serwisu.
- Preferuj **jednokierunkowe `@ManyToOne`** (np. `ClickEvent → ShortUrl`). Kolekcję po drugiej stronie dodawaj tylko wtedy, gdy naprawdę nawigujesz w tę stronę. Statystyki lepiej policzyć zapytaniem (`count`, `group by`) niż ładować tysiące zdarzeń do listy.
- Przy relacji dwukierunkowej stroną właścicielską jest ta z kluczem obcym (`@ManyToOne`). Druga ma `mappedBy`. Obie strony ustawiaj jedną metodą pomocniczą (`addX`/`removeX`).
- `cascade` tylko z rodzica na dzieci, które bez niego nie istnieją. Nigdy `CascadeType.ALL`/`REMOVE` na `@ManyToOne`, bo usunięcie dziecka usunęłoby rodzica.
- Kolekcje mapuj jako `Set` albo `List` z jednym `JOIN FETCH` na zapytanie. Dwa `JOIN FETCH` na dwie listy rzucają `MultipleBagFetchException`.

## 3. Problem N+1
**Co to jest:** 1 zapytanie pobiera N wierszy, a potem dla każdego wiersza leci osobne zapytanie o powiązane dane. Przy 50 linkach to 51 zapytań zamiast 1–2. Lokalnie nie widać różnicy, na produkcji strona zwalnia liniowo z ilością danych.

**Typowe źródła:**
- pętla po wynikach, która woła getter relacji (`link.getOwner().getName()`),
- mapowanie listy encji na DTO, gdy DTO czyta relację,
- `@ManyToOne` z domyślnym `EAGER`: Hibernate dociąga relację osobnym zapytaniem dla każdego wiersza, nawet gdy jej nie używasz,
- `toString`/`equals`/serializacja JSON dotykające relacji.

**Jak naprawić (od najprostszego):**
1. **Projekcja DTO**, gdy dane są tylko do odczytu, np. rekord w JPQL: `select new pl.zsz.urlshortener.dto.LinkStats(s.code, count(c)) from ...`. Albo interfejs projekcji w Spring Data. Pobiera tylko potrzebne kolumny i nie zarządza encjami.
2. **`JOIN FETCH`** w `@Query`, gdy potrzebujesz encji z relacją: `select c from ClickEvent c join fetch c.shortUrl where ...`.
3. **`@EntityGraph(attributePaths = "shortUrl")`** na metodzie repozytorium. Ten sam efekt bez pisania JPQL.
4. **`spring.jpa.properties.hibernate.default_batch_fetch_size: 50`** jako siatka bezpieczeństwa: zamienia N zapytań na N/50 zapytań z `IN (...)`.

**Pułapka paginacji:** `JOIN FETCH` kolekcji razem z `Pageable` każe Hibernate pobrać **wszystko** i stronicować w pamięci (ostrzeżenie `HHH90003004`). Stronicuj najpierw same identyfikatory, potem pobierz encje z `JOIN FETCH ... where id in :ids`, albo użyj projekcji.

**Jak wykryć:** patrz §7. Liczba zapytań nie może rosnąć razem z liczbą wierszy.

## 4. Kontekst persystencji i transakcje
- **`open-in-view: false`** (już w `application.yml`). Po wyjściu z metody serwisu encje są odłączone, a leniwe relacje niedostępne. To celowe: wszystko, czego potrzebuje odpowiedź, pobierz i zmapuj na DTO **wewnątrz** transakcji serwisu.
- **Dirty checking:** zmiana pola zarządzanej encji w transakcji zostanie zapisana przy commicie, także bez `save()`. Nie modyfikuj encji „tylko do obliczeń”. `save()` na encji już zarządzanej nic nie robi, więc go nie dopisuj.
- **`@Transactional(readOnly = true)`** dla odczytów. Hibernate pomija wtedy dirty checking i flush, a intencja jest jasna.
- **`@Transactional` działa przez proxy:** tylko na metodach `public` wywoływanych **z innego beana**. Wywołanie `this.inna()` w tej samej klasie omija adnotację.
- **Nie trzymaj transakcji podczas wolnych operacji** (HTTP do innej usługi, długie obliczenia). Transakcja trzyma połączenie z puli.
- `findById` od razu robi `SELECT`. `getReferenceById` zwraca proxy bez zapytania: przydaje się, gdy potrzebujesz tylko klucza obcego do zapisu relacji.

## 5. Zapytania w repozytoriach
- **Metody pochodne** (`findByCode`, `existsByCode`) do prostych warunków. Pojedynczy wynik zwracaj jako `Optional<T>`, nie `null`. `existsBy...` jest tańsze niż `findBy...` + sprawdzenie, bo nie mapuje encji.
- **`@Query` w JPQL** dla złożonych warunków. Parametry zawsze przez `:nazwa` i `@Param`, nigdy przez sklejanie stringów (SQL injection).
- **Nie pobieraj całej tabeli:** żadnego `findAll()` bez limitu w kodzie produkcyjnym. Listy zawsze z `Pageable` albo limitem (`findTop20By...OrderByCreatedAtDesc`).
- Kolumny z `WHERE` i `ORDER BY` muszą mieć indeks, który dodajesz changesetem Liquibase. `UNIQUE` na `code` już go tworzy.

## 6. `@Modifying`: zapytania aktualizujące
Licznik kliknięć to `@Modifying @Query("update ShortUrl s set s.clickCount = s.clickCount + 1 where s.code = :code")`. Taki `UPDATE` idzie prosto do bazy i **omija kontekst persystencji**:
- **Encja wczytana wcześniej w tej samej transakcji ma stary `clickCount`.** Jeśli po `UPDATE` czytasz ją ponownie (w serwisie albo w teście), dostaniesz wartość z pamięci, nie z bazy. Rozwiązanie: `@Modifying(clearAutomatically = true)` albo czytaj dane przed aktualizacją i nie używaj potem tej encji do licznika.
- **Niezapisane zmiany sprzed `UPDATE` mogą nie trafić do bazy przed nim.** Gdy w tej samej transakcji coś zmieniasz i potem robisz `@Modifying`, dodaj `flushAutomatically = true`.
- Metoda zwraca `int` (liczba zmienionych wierszy). `0` oznacza, że kodu nie ma → `404`.
- Musi działać w transakcji (`@Transactional` na metodzie serwisu).
- Masowe usuwanie (np. sprzątanie wygasłych linków w FR-5) rób przez `@Modifying @Query("delete ...")`. Pochodne `deleteBy...` najpierw ładują każdą encję i usuwają je pojedynczo.

## 7. Testy i diagnostyka
- **`@DataJpaTest` jest transakcyjny i na końcu robi rollback.** Bez flusha nic nie trafia do bazy, więc constraint `UNIQUE` **nie zadziała** i test „kolizji kodu” przejdzie fałszywie. Używaj `saveAndFlush` albo `entityManager.flush()` i sprawdzaj wyjątek w momencie flusha.
- **Nieaktualne dane w teście:** po `incrementClickCount` zrób `entityManager.clear()` (albo użyj `clearAutomatically`), zanim przeczytasz encję. Inaczej asercja sprawdzi kopię z pamięci, a nie bazę.
- **Test współbieżności licznika nie może być w transakcji testu.** Wątki mają osobne transakcje i nie zobaczą niezacommitowanych danych. Taki test robi się w `@SpringBootTest` bez `@Transactional`, z czyszczeniem danych w `@BeforeEach`.
- **Podgląd SQL lokalnie** (nie commituj na stałe w `application.yml`): `logging.level.org.hibernate.SQL: debug` pokazuje zapytania, a `logging.level.org.hibernate.orm.jdbc.bind: trace` ich parametry. `spring.jpa.show-sql` jest gorsze, bo pisze na stdout z pominięciem loggera.
- **Test na N+1** dla metod, które ładują listy z relacjami: włącz `spring.jpa.properties.hibernate.generate_statistics: true` w konfiguracji testów i sprawdź liczbę zapytań:
  ```java
  Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
  stats.clear();
  service.recentLinksWithStats();
  assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(2);
  ```
  Taki test zapisany przy 3 wierszach złapie regresję, która na produkcji wyszłaby przy 3000.

## Lista kontrolna przed oddaniem
- [ ] Encja: konstruktor `protected` bez argumentów, brak `final`, brak publicznych setterów „na wszystko”, `toString` bez relacji.
- [ ] `equals`/`hashCode` domyślne albo na niezmiennym kluczu biznesowym, nie na `id`.
- [ ] Każde `@ManyToOne`/`@OneToOne` ma `fetch = LAZY`. Nigdzie `EAGER` jako obejście.
- [ ] Odczyty listy z relacją: `JOIN FETCH`, `@EntityGraph` albo projekcja. Liczba zapytań nie zależy od liczby wierszy.
- [ ] Encje mapowane na DTO wewnątrz transakcji serwisu. Encja nie wychodzi poza serwis.
- [ ] `@Modifying` ma przemyślane `clearAutomatically`/`flushAutomatically`.
- [ ] Brak nieograniczonego `findAll()`. Listy z `Pageable` lub limitem.
- [ ] Testy JPA flushują przed sprawdzeniem constraintów i czyszczą kontekst przed odczytem po `UPDATE`.
