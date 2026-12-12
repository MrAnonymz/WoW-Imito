<p align="center"><a href="../../README.md">English</a> · <a href="README.de.md">Deutsch</a> · <a href="README.cs.md">Čeština</a> · <a href="README.pl.md">Polski</a> · <a href="README.ru.md">Русский</a> · <a href="README.it.md">Italiano</a> · <a href="README.es.md">Español</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.ja.md">日本語</a> · <a href="README.tr.md">Türkçe</a> · <a href="README.ar.md">العربية</a></p>

<h3 align="center">☕ Wesprzyj rozwój</h3>

<p align="center">Jeśli lubisz WoW Imito, możesz pomóc w dalszym rozwoju projektu: <strong><a href="https://buymeacoffee.com/mranonymz">Buy Me a Coffee</a></strong> · <strong><a href="https://buy.stripe.com/fZu7sM8Gm4UA2XGaOIbII01">Wesprzyj przez Stripe</a></strong></p>

<table align="center">
  <tbody><tr>
    <td align="center"><img width="180" height="180" alt="Kod QR do wpłaty" src="https://github.com/user-attachments/assets/03e67232-7b00-475d-a5e5-cfd65cc6d4d7" /></td>
    <td align="center"><img width="158" height="180" alt="QR" src="https://github.com/user-attachments/assets/5fa4f4ed-4d05-4425-9198-6bd32894773e" /></td>
  </tr></tbody>
</table>

<h3 align="center">Podziękowania dla wspierających</h3>

<p align="center">Dziękujemy za wspieranie WoW Imito! Dobre latte sprawia, że naprawianie błędów jest nieco przyjemniejsze i mniej stresujące.</p>

<table align="center">
  <thead><tr><th>Wspierający</th></tr></thead>
  <tbody><tr><td><strong>Amunkyinatuxedo9</strong></td></tr></tbody>
</table>










![WoW Imito — Twój Azeroth. Gdziekolwiek jesteś.](../../assets/wow-imito-banner.jpg)

<h1 align="center">WoW Imito</h1>

<h3 align="center">Twój Azeroth. Twoja postać. Teraz na Androidzie.</h3>

Uruchamiaj oryginalne i zmodyfikowane klienty **World of Warcraft** na telefonach, tabletach i konsolach przenośnych z Androidem — w tym **WoW Forever z oficjalnym logowaniem i aktualizacjami przez Battle.net**. Korzystaj z **Imito Touch UI lub kontrolera**, a na konsolach przenośnych z dwoma ekranami także z **aktualizowanego na bieżąco HUD-u na drugim ekranie**. Wersje Vanilla, TBC, WotLK oraz klienty poszczególnych serwerów znajdziesz na [liście obsługiwanych klientów](#compatibility). Podczas gry nie potrzebujesz komputera.






**[Pobierz APK](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Opis najnowszej aktualizacji](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Wszystkie wydania](https://github.com/MrAnonymz/WoW-Imito/releases)**

<br>

<!-- community -->
## Kod źródłowy i współpraca

Chcesz poprawić joystick lub tłumaczenie? Utwórz fork, zbuduj osobny pakiet APK do testów i wyślij pull request. Wersja społecznościowa pokazuje podgląd diagnostyki na urządzeniu. Licencja ogranicza rozpowszechnianie autorskiego kodu projektu. Licencje innych autorów nadal obowiązują.

**[Kod](../../community/)** · **[Budowanie](../../BUILDING.md)** · **[Współpraca](../../CONTRIBUTING.md)** · **[Licencja](../../LICENSE.md)**

<br>

<a name="faq"></a>
<details>
<summary><strong>FAQ — Pobieranie, logowanie i bezpieczeństwo</strong></summary>

<details>
<summary>Dlaczego APK zajmuje około 1 GB?</summary>

WoW Imito zawiera oprogramowanie zapewniające zgodność z Windows, dzięki któremu gra działa na Androidzie. Większość pakietu stanowią Wine, Box64, środowisko linuksowe, biblioteki grafiki i dźwięku oraz pliki interfejsu dotykowego. Pliki gry są instalowane oddzielnie. Zarezerwuj dodatkowe miejsce na rozpakowane środowisko i klienta gry. APK zawiera też pliki launchera Battle.net dla WoW Forever, które stanowią znaczną część pobieranego pakietu.

</details>

<details>
<summary>Dlaczego aplikacja prosi o dostęp do wszystkich plików?</summary>

WoW Imito używa pamięci współdzielonej Androida do wyszukiwania folderów WoW w telefonie lub na karcie SD oraz do odczytu, importowania i aktualizowania plików gry. Android nazywa to uprawnienie „Dostęp do wszystkich plików”, ponieważ obejmuje ono więcej niż wybrany folder gry.

</details>

<details>
<summary>Dlaczego Android pyta o zgodę na instalowanie z tego źródła?</summary>

Mechanizm aktualizacji korzysta z instalatora pakietów Androida do instalowania nowych wersji WoW Imito. Jeśli dostępna jest mniejsza aktualizacja różnicowa, aplikacja odtwarza z niej APK i sprawdza jego sumę SHA-256 przed przekazaniem go do Androida. Aktualizacje można też instalować ręcznie z GitHuba.

</details>

<details>
<summary>Gdzie wpisuję hasło do gry?</summary>

W klasycznych klientach logowanie odbywa się na ekranie logowania klienta gry dla wybranego serwera. W WoW Forever aplikacja otwiera do logowania launcher Battle.net firmy Blizzard. Samo WoW Imito nie wymaga osobnego konta. Używaj innego hasła dla każdego serwera społeczności i pozostaw włączone zabezpieczenia konta Battle.net.

</details>

<details>
<summary>Jakie dane są wysyłane, gdy zgłaszam problem?</summary>

Wysłane zgłoszenie zawiera dane diagnostyczne, takie jak model urządzenia, wersja aplikacji, klient gry i informacje o błędzie, a także Twoją notatkę. Usługa przekazująca zgłoszenia publikuje je jako publiczne zgłoszenia na GitHubie. Automatyczne raporty o awariach są domyślnie wyłączone. Nie wpisuj do notatki haseł ani danych osobowych.

</details>

<details>
<summary>Dlaczego antywirus lub analiza AI mogą oznaczyć APK jako podejrzany?</summary>

Skaner może wskazać szeroki dostęp do pamięci, instalator aktualizacji, komponenty binarne lub natywne hooki. Hooki pomagają połączyć grafikę, okna i sterowanie gry z Androidem. Analiza statyczna pozwala wskazać zagrożenia do sprawdzenia. Nie weryfikuje całego zachowania podczas działania, a sama ocena ryzyka nie dowodzi obecności złośliwego kodu. Launcher Battle.net to przykład zamkniętego komponentu dostarczanego jako plik binarny. [Informacje o komponentach zewnętrznych](../../THIRD-PARTY-NOTICES.txt)

</details>

<details>
<summary>Jak zweryfikować pobrany plik?</summary>

Pobierz APK ze strony GitHub i porównaj jego SHA-256 z plikiem `SHA256SUMS.txt` z tego samego wydania. W systemie Windows użyj `Get-FileHash .\WoW-Imito-Public.apk -Algorithm SHA256`. Android sprawdza podpis APK oraz to, czy aktualizacja ma taką samą tożsamość podpisującego jak zainstalowana aplikacja. Porównanie z zaufanym wydaniem pozwala sprawdzić integralność i pochodzenie pliku. [Wydania WoW Imito](https://github.com/MrAnonymz/WoW-Imito/releases)

</details>

</details>

<br>

> [!IMPORTANT]
> **Wystąpił błąd? W WoW Imito otwórz Settings > Report problem.** Opisz, co się stało i co wtedy robiłeś. Aplikacja dołącza do zgłoszenia informacje o urządzeniu i grze, które pomagają ustalić przyczynę problemu.
>
> Aby **zaproponować nową funkcję lub obsługę kolejnego urządzenia albo klienta gry**, wybierz **Other** i opisz, co chciałbyś dodać.
>
> Jeśli WoW Imito się nie otwiera, [utwórz zgłoszenie na GitHubie](https://github.com/MrAnonymz/WoW-Imito/issues/new/choose) i podaj model urządzenia, wersję Androida, wersję aplikacji oraz widoczny komunikat o błędzie.

## Zacznij grać

**Wymagane są Android 12 lub nowszy, 4 GB RAM, procesor ARM64, układ graficzny z obsługą interfejsu Vulkan (aplikacja działa również z OpenGL, ale z niższą wydajnością) i 64-bitowy Android. Forever wymaga co najmniej 8 GB RAM.** Aplikacja nie zawiera plików gry ani kont na serwerach.

1. Zainstaluj WoW Imito i uruchom aplikację.
2. Skopiuj pełnego klienta wymaganego przez Twój serwer do pamięci wewnętrznej lub na kartę SD albo pobierz plik ZIP przez **Game files**. W przypadku **Forever** wybierz go z listy klientów; logowaniem, pobieraniem i aktualizacjami zajmuje się oficjalny Battle.net. Pierwsza konfiguracja może potrwać kilka minut.
3. Wybierz wykrytego klienta i potwierdź adres jego serwera, gdy pojawi się odpowiedni monit. W **Game files** możesz ręcznie wybrać folder, a w **Settings > Set realm** zmienić serwer.
4. Dotknij **PLAY**, zaloguj się i wybierz swoją postać.

<br>

<h3 align="center">Konfiguracja WoW Imito krok po kroku (wideo)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=8TMx93QF6KE">
    <img src="https://i.ytimg.com/vi/8TMx93QF6KE/maxresdefault.jpg" alt="Konfiguracja WoW Imito krok po kroku (wideo)" width="720">
  </a>
</p>

<br>

Aktualizacje aplikacji są proponowane automatycznie. Gdy to możliwe, pobierane są mniejsze pakiety różnicowe. Włącz **Options > Support > Automatically update WoW Imito**, aby pobieranie i instalacja odbywały się automatycznie; Android może nadal wymagać uprawnienia lub potwierdzenia. Dotknij nazwy lub numeru wersji aplikacji w launcherze, aby przeczytać opis aktualizacji bez połączenia z internetem.

<details>
<summary><strong>Sprzęt i miejsce na dane</strong></summary>

Dla klasycznych klientów sugerowany punkt wyjścia to **wydajność klasy Snapdragon 640 i 4 GB RAM**. Obsługa grafiki i wydajność zależą od urządzenia.

| Klient | Zalecane wolne miejsce przed instalacją |
| --- | --- |
| Vanilla / TBC | 8 GB / 12 GB |
| Standardowy WotLK | 22 GB |
| Wrath Rebuffed | 30 GB |
| Społecznościowy klient CoA / Descension | 50 GB |

Zapotrzebowanie na miejsce zależy od klienta i aktualizacji. Potrzebujesz pełnego klienta wymaganego przez wybrany serwer, połączenia z internetem oraz własnego konta.

</details>

## Funkcje i sterowanie

<br>

<h3 align="center">Funkcje Imito Touch UI (wideo)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=hhpCpuW05fU">
    <img src="https://i.ytimg.com/vi/hhpCpuW05fU/maxresdefault.jpg" alt="Funkcje Imito Touch UI (wideo)" width="720">
  </a>
</p>

<br>

- **Imito Touch UI:** przesuwane elementy sterowania z możliwością zmiany rozmiaru oraz przypinany czat. Otwórz **Menu > Touch UI > Show tutorial**, aby poznać sterowanie; **Save & reload** zapisuje układ.
- **Kontrolery i addony:** ConsolePort oraz opcjonalne addony, których dostępność zależy od klienta gry; szczegóły konfiguracji znajdziesz poniżej.
- **Konsole przenośne z dwoma ekranami:** aktualizowane na bieżąco minimapa, czat, zadania oraz informacje o postaci i celu na oddzielnym ekranie. Włącz **Options > Controller > Second-screen controls**; ponowne połączenie umożliwia **Displays**. Dostępne są również widoki touchpada i klawiatury.
- **Opcje wydajności:** limity ECO **30, 40, 50 lub 60 FPS**, **Low specs** i import sterowników Vulkan dla Androida (**.zip / .wcp**) dla klasycznych klientów w **Options > Graphics > Graphics driver**. Aplikacja sprawdza sterownik przed jego zastosowaniem. Domyślnie wybrana pozostaje opcja **Automatic**.
- **Języki:** angielski, niemiecki, czeski, polski, rosyjski, włoski, hiszpański, chiński uproszczony, japoński, turecki i arabski. **Options > Game > Language** zmienia język aplikacji, Touch UI i opisów aktualizacji dostępnych offline. Domyślnym językiem jest angielski; tłumaczenia przygotowane z pomocą AI mogą zawierać błędy — prosimy o ich zgłaszanie.

> [!TIP]
> **W Forever zdecydowanie zalecamy ECO 30–40 FPS**, aby zmniejszyć obciążenie CPU/GPU i temperaturę. Wydajność zależy od urządzenia, ustawień i sceny w grze.

<a name="compatibility"></a>

## Obsługiwane klienty i urządzenia

<details>
<summary><strong>Obsługiwane i przetestowane klienty</strong></summary>

| Klient | Testy w grze | Aktualizacje gry |
| :--- | :--- | :--- |
| **World of Warcraft - Forever (8 GB+ RAM)** | ✅ Przetestowano | Oficjalne logowanie, pobieranie i aktualizacje przez Battle.net |
| **WoW Vanilla 1.12.1** | ✅ Przetestowano na lokalnym serwerze testowym | Użyj standardowej metody aktualizacji swojego serwera |
| **The Burning Crusade 2.4.3** | ✅ Przetestowano na lokalnym serwerze testowym | Użyj standardowej metody aktualizacji swojego serwera |
| **Wrath of the Lich King 3.3.5a** | ✅ Przetestowano | Użyj standardowej metody aktualizacji swojego serwera |
| **Warmane WotLK 3.3.5a** | ✅ Przetestowano | Użyj standardowej metody aktualizacji swojego serwera |
| **[Społecznościowy klient CoA / Descension](https://coa-development.org/)** | ✅ Przetestowano na lokalnym serwerze testowym | Aktualizacje bezpośrednio w WoW Imito |
| **[Wrath Rebuffed](https://whitemane.gg/en)** | ✅ Przetestowano | Aktualizacje bezpośrednio w WoW Imito |
| **[Project Epoch Reborn (3.3.5a)](https://project-epoch.org/)** | ✅ Przetestowano | Aktualizacje bezpośrednio w WoW Imito |
| **Grimfall (3.3.5a)** | ✅ Przetestowano | Aktualizacje bezpośrednio w WoW Imito |
| **OctoWoW (Vanilla)** | ✅ Przetestowano w grze | Aktualizacje bezpośrednio w WoW Imito |
| **Triumvirate (3.3.5a)** | ✅ Przetestowano w grze | Aktualizacje bezpośrednio w WoW Imito |

Użyj pełnego klienta swojego serwera. Wpis CoA dotyczy dystrybucji społecznościowej, a nie potwierdzonego testu oficjalnej usługi Ascension.

Aby uruchomić obsługiwane aktualizacje gry, użyj **PLAY** lub **Settings > Update [client name]**. Standardowe klienty Vanilla, TBC i Wrath korzystają z metody aktualizacji danego serwera. Aby poprawić wydajność Rebuffed, wypróbuj **Settings > Text rendering > Original WoW**.

</details>

<details>
<summary><strong>Obsługiwane i potwierdzone urządzenia</strong></summary>

Znaczniki potwierdzają pomyślne testy w grze, a nie gwarantowaną liczbę FPS. Inne urządzenia również mogą działać.

| Urządzenie | Potwierdzone działanie |
| :--- | :---: |
| **Samsung Galaxy S26 (SM-S942B)** | ✅ |
| **Samsung Galaxy S21 FE (SM-G990B2)** | ✅ |
| **Samsung Galaxy A05 (SM-A055F)** | ✅ |
| **Samsung Galaxy A15 LTE (SM-A155F)** | ✅ |
| **Samsung Galaxy A26 5G (SM-A266B)** | ✅ |
| **Samsung Galaxy Tab S10+ (SM-X820)** | ✅ |
| **Samsung Galaxy S23 Ultra** | ✅ |
| **Samsung Galaxy S26 Ultra** | ✅ |
| **Motorola Edge 70 Max** | ✅ |
| **AYN Odin 2** | ✅ |
| **POCO X7 Pro** | ✅ |
| **Google Pixel 10 Pro XL** | ✅ |
| **Samsung Galaxy Z Fold7** | ✅ |
| **Samsung Galaxy S25 (SM-S931B)** | ✅ |
| **Samsung Galaxy Tab S6 LTE (SM-T865)** | ✅ |
| **OnePlus Nord CE 3 Lite** | ✅ |
| **Redmi Note 11 (Snapdragon 680)** | ✅ |
| **POCO F3** | ✅ |
| **POCO F8 Ultra** | ✅ |
| **POCO X6 5G (23122PCD1G)** | ✅ |
| **HONOR X8d (LNA-LX3)** | ✅ |
| **AYN Thor** | ✅ |
| **Nubia Neo 2 5G (Z2352N)** | [WotLK 3.3.5a](https://github.com/MrAnonymz/WoW-Imito/issues/241) |
| **Motorola g100** | [WotLK 3.3.5a](https://github.com/MrAnonymz/WoW-Imito/issues/284) |

[Potwierdź działanie swojego urządzenia](https://github.com/MrAnonymz/WoW-Imito/issues/new?template=device-confirmation.yml), aby pomóc rozszerzyć listę. Pixel 10 Pro XL został potwierdzony z własnymi ustawieniami grafiki zastosowanymi przez gracza.

</details>

<details>
<summary><strong>Pomiary FPS</strong></summary>

**Klasyczne klienty — [1.4.1](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.4.1), HD 1280 × 720, niskie ustawienia grafiki. Bez ruchu / podczas poruszania kamerą:**

| Klient | S21 | S26 |
| --- | --- | --- |
| Vanilla 1.12.1 | 105.5 / 75.5 | 174.5 / 128.5 |
| The Burning Crusade 2.4.3 | 102 / 77.5 | 191 / 120 |
| Wrath of The Lich King 3.3.5a | — | 135.5 / 123 |
| Wrath 3.3.5a (Warmane) | — | 110.5 / 84 |
| Wrath Rebuffed | — | 100.5 / 73 |
| Grimfall | — | 150 / 117 |
| Project Epoch Reborn | — | 95.5 / 84 |
| OctoWoW | 102 / 92 | 163.5 / 124.5 |
| Triumvirate | — | 177.5 / 133 |
| CoA / Descension | — | 102 / 86.5 |

**Forever — [1.5.0](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.5.0), HD, niskie ustawienia grafiki, skala renderowania 85%, ECO wyłączone:**

| Klient | S26 bez ruchu | S26 podczas poruszania kamerą |
| --- | ---: | ---: |
| World of Warcraft - Forever | 46.0 FPS | 55.9 FPS |

Wyniki zależą od sprzętu, ustawień grafiki, addonów, złożoności sceny i temperatury.

</details>

<details>
<summary><strong>Addony i konfiguracja kontrolera</strong></summary>

Opcjonalne addony są **domyślnie wyłączone**; włącz je przez **AddOns** na ekranie wyboru postaci. Dostępność zależy od klienta:

**Bagnon, ConsolePort, LoseControl, NotPlater, OmniCC, Titan Panel, Immersion, AtlasLoot Enhanced, GearScoreLite, Deadly Boss Mods, SexyMap i X-Perl UnitFrames.**

**MoveAnything** i **MinimapButtonBag** są **domyślnie włączone**. Po zmianie addonów podczas gry użyj **/reload**.

We Wrath wybierz **Imito Touch UI** lub **ConsolePort** i pozostaw włączone **WoW Imito Input**. Podłączenie kontrolera nie zmienia tego wyboru. Oryginalne Vanilla i TBC oferują opcjonalny **ConsolePort Legacy**; aby wrócić do Touch UI, wyłącz go i przeładuj interfejs.

</details>

## Zrzuty ekranu z gry

![Rozgrywka w WoW Imito](../../assets/screenshots/gameplay-01.png)

![Okno dialogowe zadania w WoW Imito](../../assets/screenshots/gameplay-02.png)

![Ekwipunek w WoW Imito](../../assets/screenshots/gameplay-03.png)


---

Projekt prowadzi **Mr Anonymz**. Nieoficjalny projekt społecznościowy, niezwiązany z Blizzard Entertainment ani wymienionymi serwerami. [Podziękowania dla podmiotów trzecich i licencje](../../THIRD-PARTY-NOTICES.txt) · [Autorzy logo](../../assets/clients/CREDITS.txt).
