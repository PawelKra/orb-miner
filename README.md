# Sphere Sweeper

Saper na kuli. Plansza to sfera pokryta sześciokątami, a dokładnie 12 pól to pięciokąty.
Kulę obracasz palcem w dowolną stronę, a pola odkrywasz i oznaczasz flagami jak w klasycznym Saperze.

Siatka powstaje z dwudziestościanu foremnego (ikosaedru). Gra dzieli każdą ścianę na mniejsze trójkąty
z częstotliwością `n` i rzutuje wierzchołki na sferę. Każdy wierzchołek tej siatki staje się jednym polem.
Taki podział nazywa się wielościanem Goldberga. Liczba pól wynosi `10·n² + 2`.

## Sterowanie

| Gest | Działanie |
|------|-----------|
| Przeciągnięcie jednym palcem | Obraca kulę (z bezwładnością po puszczeniu) |
| Rozsunięcie lub zsunięcie dwóch palców | Przybliża lub oddala kulę |
| Pojedyncze dotknięcie zakrytego pola | Odkrywa pole (z opóźnieniem ok. 250 ms, żeby odróżnić je od podwójnego dotknięcia) |
| Podwójne dotknięcie zakrytego pola | Stawia lub zdejmuje flagę |
| Dotknięcie, a zaraz potem przytrzymanie tego samego zakrytego pola | W trybie podwójnego dotknięcia stawia lub zdejmuje flagę i nigdy nie odkrywa pola |
| Podwójne dotknięcie odkrytej liczby | Akord: gdy flagi i trafione miny w zasięgu pola równają się jego liczbie, odkrywa pozostałe zakryte pola w zasięgu |
| Pojedyncze dotknięcie odkrytego pola dalekiego zasięgu | Włącza lub wyłącza podświetlenie jego zasięgu na kuli |
| Przytrzymanie odkrytej liczby przez ok. 400 ms | Gdy wszystkie zakryte pola w zasięgu muszą być minami, stawia na nich flagi. W przeciwnym razie telefon krótko wibruje |

Zasięg pola to pola, które liczy jego liczba.
Podświetlenie zasięgu znika przy następnym ruchu albo po dotknięciu innego pola. Obrót i przybliżenie kuli go nie wyłączają.
Przytrzymanie odkrytej liczby działa w obu trybach sterowania.

W ustawieniach możesz włączyć tryb „Flaga przez przytrzymanie”. Wtedy:

1. Pojedyncze dotknięcie zakrytego pola odkrywa je bez opóźnienia.
2. Przytrzymanie zakrytego pola przez ok. 400 ms stawia lub zdejmuje flagę.
3. Pojedyncze dotknięcie odkrytej liczby robi akord.
   Na polu dalekiego zasięgu akord zachodzi tylko wtedy, gdy coś odkryje. W przeciwnym razie dotknięcie włącza lub wyłącza podświetlenie zasięgu.
4. Podwójne dotknięcie działa jak dwa pojedyncze.

Dotknięcie działa tylko na polach z przodu kuli. Ruch palca dłuższy niż próg przesunięcia to zawsze obrót, nigdy dotknięcie.

## Zasady

1. Liczba na odkrytym polu mówi, ile min leży na polach sąsiednich (5 albo 6 sąsiadów).
2. Gra startuje z już odkrytym obszarem. Kula obraca się tak, że pole startowe leży na środku widoku, a pulsujący pierścień je wskazuje.
   Generator rozkłada miny tak, że całą planszę rozwiążesz od tego obszaru samą logiką, bez zgadywania.
3. Odkrycie pola z zerem odkrywa cały spójny obszar zer i jego obramowanie z liczbami.
4. Wygrywasz, gdy odkryjesz wszystkie pola bez min.
5. Ściany to świecące linie na krawędziach pól. Liczba nie liczy min po drugiej stronie ściany, a odkrywanie zer nie przechodzi przez ścianę.
6. Pokoje to części lądu oddzielone ścianami. Dwa pokoje łączy najwyżej jedno przejście, czyli przerwa w ścianie szeroka na jedną krawędź pola.
   Ściana między pokojami działa jak każda ściana, a przejście jak zwykła krawędź: pola po jego obu stronach są sąsiadami, a odkrywanie zer przechodzi do następnego pokoju tylko tędy.
   Stykające się pokoje bez przejścia dzieli pełna ściana.
7. Pola dalekiego zasięgu mają złoty pierścień. Ich liczba liczy miny w dwóch pierścieniach sąsiadów (do 18 pól), też bez przechodzenia przez ściany.
8. Pola liniowe mają liczbę ze strzałką przy jednym boku. Ich liczba nie liczy sąsiadów, tylko miny w prostym rzędzie pól, który biegnie od pola w stronę strzałki.
   Rząd przechodzi przez każdy sześciokąt na wprost, z boku na bok przeciwległy. Kończy się przed ścianą albo brzegiem lądu, na pięciokącie albo po `2·n` polach.
   Na planszy z pokojami pole liniowe stoi przy przejściu, a jego rząd biegnie przez przejście w głąb następnego pokoju.
   Po odkryciu pola liniowego cienka linia pokazuje jego rząd. Zero na takim polu odkrywa cały rząd.
   Gdy w rzędzie nie ma min, pole pokazuje 0 ze strzałką, ale bez linii rzędu. Sąsiedzi spoza rzędu wciąż mogą być minami.
9. Ocean to ciemna woda na kuli. Pola oceanu nie biorą udziału w grze: nie mają min ani liczb, nie da się ich kliknąć i żadna liczba ich nie liczy.
   Ocean występuje tylko w kampanii. Na planszy z oceanem ląd tworzy kilka wysp, a ocean zajmuje od 20 do 35% pól. Wyspy nigdy się nie stykają, łączą je tylko przeskoki.
10. Przeskok to para odległych pól z takim samym znakiem w tym samym kolorze. Na zakrytym polu znak to pierścień z kropką, na odkrytym cienki pierścień przy brzegu.
    Oba pola przeskoku są dla siebie dodatkowymi sąsiadami: liczba każdego z nich liczy też drugie pole pary, a odkrywanie zer przechodzi przez przeskok. Na polach przeskoków nigdy nie ma min.
11. Pole z kłódką ukrywa swoją liczbę. Licznik na kłódce mówi, ile pól musisz jeszcze odkryć, żeby kłódka się otworzyła.
    Bez pokoi kłódka liczy odkryte pola na całej kuli. Na planszy z pokojami kłódka stoi przy wyjściu ze swojego pokoju, obok przejścia albo przeskoku prowadzącego dalej.
    Liczy wtedy tylko pola swojego pokoju, więc otwiera się, gdy go rozwiążesz.
    Dopóki kłódka jest zamknięta, odkryte pole nie pokazuje swojej liczby, nie odkrywa sąsiednich zer i nie działa na nim akord ani flagowanie przytrzymaniem.
    Po otwarciu pole pokazuje zwykłą liczbę z małą otwartą kłódką. Na polach z kłódką nigdy nie ma min.
12. Przycisk z żarówką odkrywa bezpieczne pole, najchętniej przy już odkrytym obszarze i z przodu kuli, a potem obraca kulę w jego stronę.
13. Na większych planszach masz kilka żyć. Trafiona mina zabiera jedno życie, zostaje na kuli jako czerwone pole i liczy się jak flaga.
14. Przegrywasz, gdy stracisz ostatnie życie. Gra pokazuje wtedy wszystkie miny i błędnie postawione flagi.

Licznik u góry pokazuje liczbę min minus liczbę flag i trafionych min. Zegar startuje przy Twoim pierwszym ruchu: odkryciu, fladze, akordzie albo podpowiedzi.
Cyfry obracają się razem z widokiem: ich podstawa leży zawsze na boku pola, który na ekranie jest najbardziej poziomy.
Gra zapisuje czasy i statystyki osobno dla trybów, poziomów trudności i rozmiarów planszy opisanych niżej.

## Pomoc w grze

Ekran „Jak grać” w menu opisuje cel gry, każdy typ pola z rysunkiem oraz zasady Esencji, trudnych plansz, obu trybów gry dla dwóch graczy, Zastygłej kuli i Pogoni.
Karty typów pól nie otwierają się same: przycisk „?” w czasie gry otwiera po kolei karty wszystkich typów pól bieżącej planszy, z tym samym rysunkiem i opisem co ekran „Jak grać”.
Gdy karta jest otwarta, zegar stoi, a kula nie przyjmuje ruchów. Na planszy z samymi liczbami i flagami przycisku nie ma.

## Menu

Ekran główny ma przycisk „Zagraj ponownie”, który uruchamia ostatnio wybrany tryb z jego ostatnimi ustawieniami.
Niżej są kafelki pięciu trybów: Kampania, Gra losowa, Zastygła kula, Zombi — Pogoń i Mecz.
Każdy kafelek otwiera osobny ekran wyboru zasad i planszy. Dolny pasek prowadzi do Statystyk, ekranu „Jak grać” i Ustawień.
Ustawienia mają własny ekran. Zmienisz tam sterowanie, wibracje i motyw.

## Esencja

Esencja to Gra losowa z autopilotem. Po instalacji autopilot jest wyłączony.
Przełącznik na ekranie Gry losowej ustala, czy nowa gra startuje z autopilotem.
W trakcie gry przełączasz go przyciskiem z błyskawicą: w pionie pod przyciskiem menu, w poziomie obok przycisku podpowiedzi.
Wyłączony autopilot nie robi już żadnego ruchu. Włączony od razu działa wokół Twojego ostatniego ruchu.
Gra zapamiętuje ostatni wybór, z menu albo z gry.

Autopilot robi za Ciebie ruchy, które wynikają z jednej liczby:

1. Gdy liczba ma wokół tyle zakrytych pól, ile min jej brakuje, autopilot stawia na nich flagi.
2. Gdy liczba ma już wszystkie swoje miny, autopilot odkrywa resztę pól w jej zasięgu.

Autopilot działa lokalnie: flaguje i odkrywa tylko pola najwyżej 3 kroki od Twojego ostatniego ruchu (stała `Autopilot.ESSENCE_RADIUS`).
Przed pierwszym ruchem liczy kroki od pola startowego.
Krok prowadzi na sąsiednie pole tak, jak widzisz to na kuli (`BoardLayout.links`): ściana blokuje krok, para portali to jeden krok, ocean nie prowadzi nigdzie.
Liczba, która rozstrzyga ruch, może leżeć dalej, a zero może się rozlać poza zasięg jak przy każdym odkryciu.
Ruchy autopilota mogą umożliwić kolejne. Autopilot robi je od razu, ale wciąż tylko w zasięgu liczonym od Twojego ostatniego ruchu.
Pola, które zmienił, przez chwilę świecą.
Stuknij odkryte pole, aby przenieść tam autopilota i od razu uruchomić go w nowym zasięgu. Pole przez chwilę świeci.
W trybie flagi przez przytrzymanie stuknięcie, które może zrobić akord, najpierw robi akord. Stuknięcie pola dalekiego zasięgu nadal steruje jego podświetleniem.
Autopilot przenosi się tylko wtedy, gdy stuknięcie nie ma żadnego z tych działań. Samo przeniesienie nie jest ruchem i nie uruchamia zegara, jeśli autopilot niczego nie zmieni.
Tobie zostają ruchy dalej od Ciebie i te, które wymagają dwóch liczb albo licznika min.
Twoją flagę autopilot bierze pod uwagę tylko wtedy, gdy odkryte liczby i licznik min jej dowodzą. Błędna flaga nigdy nie prowadzi go na minę.

Gra, która startuje z włączonym autopilotem, dostaje zwykłą planszę Gry losowej wybraną z kilku losowań.
Gra wybiera tę, która zostawia Ci najwięcej ruchów niewynikających z jednej liczby, i szuka najwyżej około 0,3 s.
Na planszy Tiny autopilot rozwiązuje prawie każdą planszę sam, więc Esencja jej nie oferuje.

Gra, w której autopilot był włączony choć przez chwilę, trafia do osobnych rekordów i osobnego działu statystyk Esencji.
Gra z autopilotem wyłączonym od początku do końca liczy się jak zwykła Gra losowa.
Jeśli autopilot wygra przed pierwszym ruchem gracza, gra liczy się jako rozegrana i wygrana, ale nie ma czasu.
Autopilot i wybór planszy leżą w `logic/Autopilot.kt` i `logic/EssenceGame.kt`.

## Trudne plansze

Nad listą plansz Gry losowej wybierasz poziom: Zwykłe, Wymagające, Trudne albo Bardzo trudne. Gra zapamiętuje wybór.
Każdą planszę rozwiążesz bez zgadywania. Im wyższy poziom, tym częściej trzeba połączyć dwie liczby albo użyć licznika min.
Bardzo trudne plansze wymagają też głębszego rozumowania, które łączy co najmniej trzy liczby.
Wybór działa w Grze losowej i w Esencji, na każdym rozmiarze oprócz Maleńkiej. Zastygła kula, Pogoń i Mecz mają własne zasady trudności.

Generator v4 najpierw układa zwykłą planszę bez zgadywania. Potem przesuwa pojedyncze miny o najwyżej dwa pola i zostawia zmianę tylko wtedy, gdy planszę nadal da się rozwiązać z tego samego startu.
Otwarcie trudniejszej planszy nigdy nie jest większe niż otwarcie zwykłej planszy, z której powstała. Generator pilnuje też dolnej granicy otwarcia.
Plansze z pokojami mają własne osiągalne cele rozumowania. Przesuwana mina zostaje w swoim pokoju.
Cele, cele głębokiego rozumowania i limity prób zależą od rozmiaru i leżą w `GameConstants.kt`.
Generator zapisuje swoją wersję i poziom trudności. Stare zapisy oraz zapisane ziarna nadal odtwarzają te same plansze, także z generatora v3.

Każdy poziom ma osobne rekordy i osobne działy statystyk, także w Esencji. Rekordy zwykłych plansz się nie zmieniają.
Czasy z menu (`best_time_*`) i ich synchronizacja ze statystykami dotyczą tylko zwykłych plansz bez autopilota.
Wersje sprzed trudnych plansz pomijają ich wpisy w statystykach i w kopii zapasowej.

## Statystyki i rekordy

Po pierwszym ruchu wyjście z Gry losowej, Esencji, Zastygłej kuli, kampanii lub Pogoni oraz rozpoczęcie jej od nowa wymagają potwierdzenia. Taka przerwana gra liczy się jako przegrana.
Wiersze Gry losowej i Esencji dla plansz ze ścianami i bez ścian oraz rekordy Zastygłej kuli liczą czas z każdej wygranej, także z podpowiedzią lub utraconym życiem. Gra, którą autopilot skończył przed pierwszym ruchem gracza, nie ma czasu. Ta sama zasada dotyczy rekordów gałęzi kampanii i najlepszego czasu z menu. Gwiazdki kampanii się nie zmieniają.
Ekran Statystyk pokazuje też dział „Zombi — Pogoń” dla każdego rozmiaru (gry, wygrane, skuteczność, poziom następnej gry i najlepszy przetrwany poziom), pomoc w każdej karcie (wygrane z pomocą, użyte podpowiedzi, stracone życia) oraz listę 20 ostatnich gier.
Gra losowa i Esencja mają osobne wiersze dla plansz ze ścianami i bez ścian. Wiersz „wszystkie plansze” zachowuje też gry sprzed wersji 0.8.1, których nie da się rozdzielić na plansze ze ścianami i bez ścian.

## Rozmiary planszy

| Rozmiar | n | Pola | Miny | Gęstość min | Życia | Podpowiedzi | Ściany (max długość) | Pola dalekiego zasięgu | Pola liniowe | Pary przeskoków | Kłódki | Pokoje |
|---------|---|------|------|-------------|-------|-------------|----------------------|------------------------|--------------|-----------------|--------|--------|
| Tiny | 2 | 42 | 7 | 16,7% | 1 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| Small | 3 | 92 | 17 | 18,5% | 1 | 1 | 2 (4) | 3 | 2 | 0 | 0 | 3 |
| Medium | 4 | 162 | 32 | 19,8% | 2 | 1 | 3 (6) | 5 | 4 | 0 | 0 | 4 |
| Large | 5 | 252 | 53 | 21,0% | 3 | 2 | 4 (8) | 8 | 6 | 1 | 2 | 6 |
| Huge | 6 | 362 | 80 | 22,1% | 4 | 2 | 5 (10) | 11 | 8 | 1 | 3 | 8 |
| Giant | 8 | 642 | 145 | 22,6% | 5 | 3 | 7 (14) | 18 | 12 | 2 | 5 | 11 |
| Mega | 9 | 812 | 187 | 23,0% | 6 | 3 | 8 (16) | 22 | 14 | 2 | 6 | 14 |
| Gargantuan | 10 | 1002 | 235 | 23,5% | 7 | 4 | 9 (18) | 27 | 16 | 3 | 8 | 17 |

Gra losowa nie ma oceanu: cała kula to ląd, a gra kładzie dokładnie tyle min, ile podaje kolumna „Miny”.
Gęstość min to liczba min podzielona przez liczbę pól. Gra dla dwóch graczy używa tych samych rozmiarów, ale kładzie miny na 25% pól.
Przeskoki łączą pary odległych pól tej samej kuli.
Pokoje 0 oznaczają ląd bez pokoi. Z pokojami pola liniowe stoją tylko przy przejściach, a kłódki przy przejściach i przeskokach, więc gra stawia ich zwykle mniej, niż podaje tabela.

Wszystkie te liczby zmienisz w jednym miejscu: `app/src/main/java/com/example/spheresweeper/logic/GameConstants.kt`.

## Kampania

Kampania v2 to drzewko 150 stałych poziomów. Każdy poziom ma zawsze tę samą planszę, więc możesz go powtarzać i poprawiać wynik.

1. Pień „Początek” ma 10 poziomów na małych planszach, bez ścian i pól specjalnych.
2. Po ukończeniu całego pnia otwiera się pięć gałęzi po 20 poziomów: „Ściany”, „Daleki zasięg”, „Linie”, „Przeskoki” i „Pokoje i kłódki”.
   Każdy poziom gałęzi wymaga użycia jej mechaniki, a cel rozumowania rośnie wzdłuż gałęzi.
3. Gałąź „Mieszane” (20 poziomów) łączy ściany, pola dalekiego zasięgu i pola liniowe. Otwiera się, gdy ukończysz co najmniej 10 poziomów w każdej z tych trzech gałęzi.
4. Gałąź „Wyspy” (20 poziomów) ma od 2 do 4 wysp połączonych przeskokami i do 2 dodatkowych par przeskoków. Otwiera się, gdy ukończysz co najmniej 10 poziomów gałęzi „Przeskoki”.
5. Gałąź „Pokoje i kłódki” najpierw wprowadza same pokoje. Pierwszych 5 poziomów nie ma kłódek. Od poziomu 6 kłódki stoją przy wyjściach do kolejnych pokoi.
6. W każdej gałęzi kolejny poziom otwiera się po ukończeniu poprzedniego. Ukończony poziom zostaje otwarty.

Mapa pokazuje gałęzie w kolejności: „Ściany”, „Daleki zasięg”, „Linie”, „Przeskoki”, „Pokoje i kłódki”, „Mieszane”, „Wyspy”.
Najpierw stoją gałęzie otwierane przez pień, potem te, które otwiera postęp w innych gałęziach.

Za poziom dostajesz do 3 gwiazdek: 1 za wygraną, 1 za wygraną bez utraty życia i bez podpowiedzi oraz 1 za wygraną w czasie do limitu poziomu.
Limit czasu widać przy poziomie.
Gra zapamiętuje najlepszy wynik każdego poziomu, a słabsza powtórka go nie obniża.
Postęp ze starszej wersji zachowuje ukończone poziomy. Każdy z nich ma po aktualizacji jedną gwiazdkę.
Mapa pokazuje gwiazdki pod każdym poziomem. Pulsująca poświata wskazuje w każdej gałęzi następny poziom do zagrania.
Parametry poziomów zmienisz w tabeli `Campaign.TUNING` w pliku `app/src/main/java/com/example/spheresweeper/logic/Campaign.kt`.

## Zastygła kula

Zastygła kula to łamigłówka w stylu Hexcells i Tametsi. Ma poziom Zwykły i Trudny.

1. Od startu widzisz wszystkie liczby, jakie dostaniesz. Żadna nowa liczba się nie pojawi.
2. Każde zakryte pole wskazujesz flagą jako minę albo odkrywasz jako pole bezpieczne.
3. Odkryte pole pokazuje kreskę zamiast liczby i niczego nie odkrywa wokół siebie. Pole z liczbą 0 nie ma kreski.
4. Trafiona mina zabiera życie jak w Grze losowej. Wygrywasz, gdy odkryjesz wszystkie bezpieczne pola.

Plansza ma rozmiar, miny, życia, podpowiedzi, pola dalekiego zasięgu, pola liniowe i przeskoki jak Gra losowa.
Ściany zależą od tego samego przełącznika co w Grze losowej. Zastygła kula nie ma pokoi, kłódek ani oceanu.

Generator najpierw buduje planszę bez zgadywania i pokazuje liczby wszystkich bezpiecznych pól.
Potem ukrywa liczby w losowej kolejności, dopóki solwer (program, który rozwiązuje planszę tymi samymi regułami co gracz) wciąż rozwiązuje całą kulę z pozostałych liczb i licznika min.
Każda liczba, która zostaje, jest potrzebna. Bez niej solwer by utknął.
Najmniejsza Zwykła łamigłówka zawsze wymaga co najmniej jednego kroku, który łączy dwie liczby. Trudne łamigłówki wymagają też łączenia co najmniej trzech liczb, a większe plansze mają wyższe cele takiego rozumowania.

Zastygła kula ma własne statystyki i rekordy dla każdego rozmiaru. Trudne łamigłówki mają osobne wpisy.
Kod generatora leży w pliku `app/src/main/java/com/example/spheresweeper/logic/FrozenPuzzle.kt`.

## Zombi — Pogoń

Pogoń to Gra losowa, w której horda zombi zjada odkryte pola. Wybierzesz ją na ekranie „Zombi — Pogoń” razem z rozmiarem planszy.

1. Horda rusza z pola startowego po Twoim pierwszym ruchu: po 2 s na planszy maleńkiej, 4 s na małej, 6 s na średniej, 10 s na dużej, 14 s na ogromnej i 15 s na większych (`ZombieTrail.startDelayFor`).
2. Zjada odkryte pola jedno po drugim, wszerz od pola startowego. Ściany ją zatrzymują, przeskoki przenoszą.
3. Zero kosztuje hordę 0,5 jednostki ruchu, zwykła liczba 1, a barykada 1,5. Barykadą jest liczba, przy której wszystkie miny oznaczają trafione miny lub flagi wynikające z widocznych liczb albo licznika min. Błędna flaga ani trafna flaga postawiona na chybił trafił nie spowalnia hordy.
4. Zakrytych pól nie zjada. Gdy nie ma już czego jeść, powoli przechodzi przez zakryte pola obok siebie.
5. Przegrywasz, gdy horda zje ostatnie odkryte pole, przy którym coś jeszcze możesz zrobić. Wygrywasz jak w Grze losowej.
6. Każda podpowiedź przyspiesza hordę.

Horda niczego na planszy nie zmienia: zjedzone pole zachowuje liczbę i wciąż możesz na nim grać.
Zjedzone pola mają zielonkawy odcień. Gdy czoło hordy jest po drugiej stronie kuli, strzałka przy brzegu kuli pokazuje, gdzie je szukać.
Pasek pod przyciskiem menu (w poziomie: u góry, między kolumnami przycisków) pokazuje, ile sekund przewagi Ci zostało, jeśli nic nie odkryjesz.

Każdy rozmiar ma własny poziom od 1 do 10. Pierwsza gra ma poziom 3.
Wygrana podnosi poziom o jeden, przegrana go obniża. Po pierwszym ruchu wyjście z gry lub jej restart liczy się jako przegrana.
Prędkość hordy zależy od poziomu i od Twojego tempa: mediany z ostatnich 10 wygranych zwykłych Gier losowych tego rozmiaru, bez Esencji i trudniejszych plansz (`ZombiePace`). Mnożnik rośnie od 0,40 na poziomie 1 do około 1,15 na poziomie 10, coraz mniejszymi krokami.
Pogoń ma w statystykach własny dział, ale nie ustanawia rekordów czasu i nie liczy się w pozostałych wierszach. Jej poziomy trafiają do kopii wyników w pliku.

Horda biegnie na zegarze gry. Stoi przed pierwszym ruchem, gdy aplikacja jest w tle i gdy otwarte są karty typów pól.
Dlatego przycisk „?” znika po Twoim pierwszym ruchu.
Kod hordy i poziomów leży w plikach `logic/ZombieTrail.kt` i `logic/ZombieProgress.kt`.

## Gra przerwana przez system

Gdy system zamknie aplikację w tle, gra wraca przy następnym starcie tam, gdzie ją zostawiłeś.
Dotyczy to Gry losowej, Esencji razem z ruchami autopilota, Zastygłej kuli, Pogoni, poziomów kampanii i Meczu.
Po aktualizacji wraca też zwykła Gra losowa, poziom kampanii lub Mecz przerwany w wersji 0.7.3.
Pogoń zapisuje stan hordy i wraca przy następnym uruchomieniu. Jeśli zapisu nie da się odtworzyć, gra pokazuje komunikat, niczego nie liczy i nie zmienia poziomu Pogoni.

## Motywy

Wygląd gry zmienisz na ekranie „Ustawienia”, w części „Motyw”.
Wybór działa od razu, a gra go zapamiętuje.
Każdy motyw ma własne kolory kuli i ekranów oraz tło. Motywy pastelowe mają też szeryfową czcionkę.

| Motyw | Charakter | Czcionka |
|---|---|---|
| Akwarela (domyślny) | przygaszony błękit i szary fiolet, jasne odkryte pola | Lora 600 |
| Szałwia | szarozielona szałwia i pudrowy róż | Libre Baskerville 700 |
| Porcelana | biel i wyblakły kobalt | EB Garamond 600 |
| Zmierzch | ciemny: grafit, śliwka, przykurzony róż | Crimson Pro 600 |
| Kosmos | ciemny: neonowa kula na tle z gwiazdami | systemowa |

Cyfry na odkrytych polach mają kontrast co najmniej 4,5:1 względem pola w motywach Akwarela, Szałwia, Porcelana i Zmierzch.
Tekst ekranów, także najbledszy, ma kontrast co najmniej 4,5:1 względem tła i paneli we wszystkich motywach.

### Jak dodać motyw

1. Dopisz wpis `GameTheme(...)` do listy `GameThemes.all` w pliku `app/src/main/java/com/example/spheresweeper/ui/theme/GameThemes.kt`.
   Kolejność listy to kolejność w ustawieniach, a pierwszy wpis jest motywem domyślnym.
   Jasny motyw w pastelach zbudujesz funkcjami `pastelSphere` i `pastelUi`.
2. Dodaj nazwę motywu (`theme_<id>`) do obu plików `strings_ui.xml`: `res/values/` i `res/values-en/`.
3. Dodaj statyczny plik TTF czcionki do `app/src/main/res/font/` (małe litery i podkreślenia w nazwie).
   Nie używaj czcionek zmiennych (variable), bo `minSdk` to 24.
4. Dołącz licencję czcionki do `app/src/main/assets/licenses/`.

Identyfikator `id` zapisuje się w ustawieniach. Nie zmieniaj go w istniejącym motywie.
Nieznany identyfikator oznacza motyw domyślny.

### Licencje czcionek

Wszystkie dołączone czcionki są na licencji SIL Open Font License 1.1.
Pliki TTF pochodzą z Google Fonts, a teksty licencji leżą w `app/src/main/assets/licenses/`:

- Lora — The Lora Project Authors, `lora_ofl.txt`,
- Libre Baskerville — The Libre Baskerville Project Authors, `libre_baskerville_ofl.txt`,
- EB Garamond — The EB Garamond Project Authors, `eb_garamond_ofl.txt`,
- Crimson Pro — The Crimson Pro Project Authors, `crimson_pro_ofl.txt`.

## Języki

Gra mówi po polsku i po angielsku. Język wybierzesz na ekranie „Ustawienia”, w części „Język”.
Opcja „Systemowy” (domyślna) bierze język z ustawień telefonu. Nazwy języków są zawsze w ich własnym brzmieniu: „Polski”, „English”.
Wybór działa od razu, a gra go zapamiętuje.

Od Androida 13 wybór trafia do systemowego ustawienia języka aplikacji (`LocaleManager`).
Ten sam wybór widać więc w ustawieniach telefonu, w części „Języki aplikacji”, i tam też można go zmienić.
Na starszych wersjach gra zapisuje wybór we własnych ustawieniach i nakłada język na ekran aktywności przy każdym starcie.
Kod obu ścieżek leży w `ui/AppLocale.kt` i nie wymaga dodatkowych bibliotek.

### Jak dodać język

1. Utwórz katalog `app/src/main/res/values-<tag>/` z tłumaczeniem wszystkich plików `strings*.xml` z `res/values/`.
   `<tag>` to kod języka, np. `de`. Każdy tekst musi mieć tę samą nazwę co w `res/values/`.
2. Dopisz wpis `AppLanguage("<tag>", "<nazwa języka w tym języku>")` do listy `AppLanguages.all` w pliku `app/src/main/java/com/example/spheresweeper/logic/AppLanguages.kt`.
   Kolejność listy to kolejność w ustawieniach, zaraz po opcji „Systemowy”.
3. Dopisz linię `<locale android:name="<tag>" />` do pliku `app/src/main/res/xml/locales_config.xml`.

Polski leży w `res/values/`, więc to on jest językiem zapasowym dla tekstów bez tłumaczenia.

## Wersje narzędzi

| Narzędzie | Wersja |
|-----------|--------|
| Android Gradle Plugin (AGP) | 8.5.2 |
| Gradle | 8.7 |
| Kotlin | 1.9.24 |
| Kompilator Compose (`kotlinCompilerExtensionVersion`) | 1.5.14 |
| Compose BOM | 2024.06.00 |
| JDK | 17 |
| compileSdk / targetSdk | 34 |
| minSdk | 24 (Android 7.0) |

Wersje bibliotek są w pliku `gradle/libs.versions.toml` (katalog wersji Gradle).

## Budowanie lokalne

Potrzebujesz JDK 17 i Android SDK z platformą 34.
Ścieżkę do SDK podaj w zmiennej `ANDROID_HOME` albo w pliku `local.properties` (`sdk.dir=...`).

```bash
./gradlew testDebugUnitTest assembleDebug
```

Gotowy plik APK znajdziesz tutaj:

```
app/build/outputs/apk/debug/app-debug.apk
```

Instalacja na telefonie podłączonym przez USB:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Wersję release zbudujesz poleceniem `./gradlew assembleRelease`.
Bez zmiennych podpisu (opis niżej) Gradle podpisze ją kluczem debug, więc budowanie zawsze się uda.

## Pobieranie APK z GitHub Actions

Każdy push, pull request i ręczne uruchomienie buduje APK w GitHub Actions.

1. Otwórz repozytorium na GitHubie i przejdź do zakładki **Actions**.
2. Wybierz workflow **Build** i kliknij ostatni udany przebieg (zielony znacznik).
3. Na dole strony, w sekcji **Artifacts**, pobierz `SphereSweeper-debug-apk`.
4. Rozpakuj archiwum ZIP i zainstaluj plik `.apk` na telefonie.

Do instalacji spoza Sklepu Play telefon musi zezwalać na instalację z nieznanych źródeł.

## Wydania (release)

Wydanie tworzy tag zaczynający się od `v`:

```bash
git tag v1.0.0
git push origin v1.0.0
```

Workflow uruchamia wtedy dodatkowe zadanie `release`.
Zadanie buduje APK release i dołącza go do nowego wydania w zakładce **Releases**.

- Z ustawionymi sekretami podpisu plik nazywa się `SphereSweeper-v1.0.0.apk` i jest podpisany Twoim kluczem.
- Bez sekretów plik nazywa się `SphereSweeper-v1.0.0-debug-signed.apk` i jest podpisany kluczem debug. Workflow nie kończy się wtedy błędem.

Przed kolejnym wydaniem zwiększ `versionCode` i `versionName` w `app/build.gradle.kts`.
Android nie zainstaluje aktualizacji z tym samym lub niższym `versionCode`.

## Podpisywanie: klucz i sekrety

### 1. Utwórz magazyn kluczy (keystore)

Keystore to plik z Twoim kluczem prywatnym. Narzędzie `keytool` jest częścią JDK.

```bash
keytool -genkeypair -v \
  -keystore sphere-sweeper-release.jks \
  -alias sphere-sweeper \
  -keyalg RSA -keysize 4096 \
  -validity 10000
```

`keytool` zapyta o hasło magazynu, hasło klucza i dane właściciela.
Zapisz oba hasła i alias w menedżerze haseł.
Plik `.jks` przechowuj poza repozytorium (`.gitignore` ignoruje `*.jks` i `*.keystore`).
Utrata klucza oznacza, że nie wydasz już aktualizacji tej samej aplikacji.

### 2. Zakoduj keystore w base64

macOS:

```bash
base64 -i sphere-sweeper-release.jks | pbcopy
```

Linux:

```bash
base64 -w 0 sphere-sweeper-release.jks > keystore.base64.txt
```

Na macOS wynik trafia od razu do schowka. Na Linuksie skopiuj zawartość pliku `keystore.base64.txt`, a potem go usuń.

### 3. Dodaj sekrety w GitHubie

Przejdź do **Settings → Secrets and variables → Actions → New repository secret** i dodaj cztery sekrety:

| Sekret | Wartość |
|--------|---------|
| `KEYSTORE_BASE64` | Tekst base64 z kroku 2 |
| `KEYSTORE_PASSWORD` | Hasło magazynu kluczy |
| `KEY_ALIAS` | Alias klucza, np. `sphere-sweeper` |
| `KEY_PASSWORD` | Hasło klucza |

Workflow dekoduje keystore do katalogu tymczasowego runnera i przekazuje Gradle zmienne
`SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` i `SIGNING_KEY_PASSWORD`.
Te same zmienne możesz ustawić lokalnie, żeby zbudować podpisany APK na swoim komputerze:

```bash
export SIGNING_STORE_FILE="$PWD/sphere-sweeper-release.jks"
export SIGNING_STORE_PASSWORD='...'
export SIGNING_KEY_ALIAS='sphere-sweeper'
export SIGNING_KEY_PASSWORD='...'
./gradlew assembleRelease
```

## Po pierwszym przebiegu CI — checklista i typowe błędy

Checklista:

1. Zadanie `build` jest zielone, a w sekcji **Artifacts** widać `SphereSweeper-debug-apk`.
2. APK z artefaktu instaluje się i uruchamia na telefonie.
3. W logu kroku „Run unit tests and assemble debug APK” testy jednostkowe przeszły (`BUILD SUCCESSFUL`).
4. Plik `gradlew` i katalog `gradle/wrapper/` są w repozytorium, a `gradlew` ma prawo wykonywania.
5. Po wypchnięciu tagu `v*` zadanie `release` dodało APK do wydania w zakładce **Releases**.
6. Nazwa pliku w wydaniu nie kończy się na `-debug-signed`, jeśli ustawiłeś sekrety podpisu.

Typowe błędy:

- **Niezgodność wersji Kotlina i kompilatora Compose.**
  Komunikat: `This version of the Compose Compiler requires Kotlin version ...`.
  Kompilator Compose 1.5.14 działa tylko z Kotlinem 1.9.24.
  Zmieniasz jedną wersję w `gradle/libs.versions.toml`? Zmień też drugą według tabeli zgodności Compose–Kotlin.
- **Brak wrappera albo brak prawa wykonywania.**
  Komunikat: `./gradlew: No such file or directory` albo `Permission denied`.
  Workflow sam generuje wrapper (`gradle wrapper --gradle-version 8.7`) i nadaje prawo `chmod +x`.
  Lokalnie wygeneruj go tym samym poleceniem i dodaj do repozytorium: `git add gradlew gradlew.bat gradle/wrapper` oraz `git update-index --chmod=+x gradlew`.
- **Wydanie podpisane kluczem debug.**
  Plik kończy się na `-debug-signed`, a log zawiera ostrzeżenie o brakujących sekretach.
  Sprawdź, czy wszystkie cztery sekrety istnieją i mają dokładnie te nazwy.
  Sprawdź też, czy `KEYSTORE_BASE64` to jedna linia bez dodatkowych znaków.
  Błędne hasło lub alias kończy się błędem `assembleRelease` (np. `Keystore was tampered with, or password was incorrect`). Wtedy popraw sekret i uruchom zadanie ponownie.
- **Zła wersja JDK.**
  Komunikat: `Android Gradle plugin requires Java 17 to run` albo `Unsupported class file major version`.
  AGP 8.5.2 wymaga JDK 17. Lokalnie ustaw `JAVA_HOME` na JDK 17. W Android Studio wybierz JDK 17 w ustawieniach Gradle.
- **Licencja Android SDK.**
  Komunikat: `Failed to install the following Android SDK packages as some licences have not been accepted`.
  Lokalnie uruchom `sdkmanager --licenses` i zaakceptuj licencje.
  Na runnerach GitHuba `ubuntu-latest` SDK i licencje są już zainstalowane.
- **Brak SDK lokalnie.**
  Komunikat: `SDK location not found`.
  Ustaw `ANDROID_HOME` albo dodaj `sdk.dir=/ścieżka/do/Android/sdk` w pliku `local.properties`.

## Struktura projektu

- `app/src/main/java/com/example/spheresweeper/logic/` — geometria sfery i zasady gry, czysty Kotlin bez zależności od Androida.
- `app/src/test/java/com/example/spheresweeper/logic/` — testy jednostkowe JUnit 4.
- `app/src/main/java/com/example/spheresweeper/ui/` — ekrany Compose, rysowanie kuli i obsługa gestów.
- `app/src/main/java/com/example/spheresweeper/ui/theme/` — motywy: model, rejestr i motyw Compose.
- `app/src/main/res/font/` i `app/src/main/assets/licenses/` — czcionki motywów i ich licencje.
- `.github/workflows/build.yml` — CI: testy, APK debug i wydania z tagów.
