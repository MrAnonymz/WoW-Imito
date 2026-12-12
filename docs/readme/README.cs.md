<p align="center"><a href="../../README.md">English</a> · <a href="README.de.md">Deutsch</a> · <a href="README.cs.md">Čeština</a> · <a href="README.pl.md">Polski</a> · <a href="README.ru.md">Русский</a> · <a href="README.it.md">Italiano</a> · <a href="README.es.md">Español</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.ja.md">日本語</a> · <a href="README.tr.md">Türkçe</a> · <a href="README.ar.md">العربية</a></p>

<h3 align="center">☕ Podpořte vývoj</h3>

<p align="center">Pokud vás WoW Imito baví, můžete pomoci s jeho dalším vývojem: <strong><a href="https://buymeacoffee.com/mranonymz">Buy Me a Coffee</a></strong> · <strong><a href="https://buy.stripe.com/fZu7sM8Gm4UA2XGaOIbII01">Přispět přes Stripe</a></strong></p>

<table align="center">
  <tbody><tr>
    <td align="center"><img width="180" height="180" alt="QR kód pro příspěvek" src="https://github.com/user-attachments/assets/03e67232-7b00-475d-a5e5-cfd65cc6d4d7" /></td>
    <td align="center"><img width="158" height="180" alt="QR" src="https://github.com/user-attachments/assets/5fa4f4ed-4d05-4425-9198-6bd32894773e" /></td>
  </tr></tbody>
</table>

<h3 align="center">Poděkování podporovatelům</h3>

<p align="center">Děkujeme, že podporujete WoW Imito! S dobrým latte je opravování chyb o něco příjemnější a méně stresující.</p>

<table align="center">
  <thead><tr><th>Podporovatel</th></tr></thead>
  <tbody><tr><td><strong>Amunkyinatuxedo9</strong></td></tr></tbody>
</table>










![WoW Imito — Váš Azeroth. Kdekoli.](../../assets/wow-imito-banner.jpg)

<h1 align="center">WoW Imito</h1>

<h3 align="center">Váš Azeroth. Vaše postava. Nyní na Androidu.</h3>

Spouštějte původní i upravené klienty **World of Warcraft** na telefonech, tabletech a herních handheldech s Androidem — včetně **WoW Forever s oficiálním přihlášením a aktualizacemi přes Battle.net**. Používejte **Imito Touch UI nebo herní ovladač** a na handheldech se dvěma displeji také **průběžně aktualizovaný HUD na druhém displeji**. Verze Vanilla, TBC, WotLK a klienty jednotlivých serverů najdete v [seznamu podporovaných klientů](#compatibility). Při hraní počítač nepotřebujete.






**[Stáhnout APK](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Nejnovější poznámky k vydání](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Všechna vydání](https://github.com/MrAnonymz/WoW-Imito/releases)**

<br>

<!-- community -->
## Zdrojový kód a příspěvky

Chceš opravit joystick nebo vylepšit překlad? Vytvoř fork, sestav samostatné vývojové APK a pošli pull request. Komunitní verze zobrazí náhled diagnostiky v zařízení. Licence omezuje šíření vlastního kódu projektu. Licence třetích stran zůstávají v platnosti.

**[Kód](../../community/)** · **[Sestavení](../../BUILDING.md)** · **[Jak přispět](../../CONTRIBUTING.md)** · **[Licence](../../LICENSE.md)**

<br>

<a name="faq"></a>
<details>
<summary><strong>FAQ — Stažení, přihlášení a zabezpečení</strong></summary>

<details>
<summary>Proč má APK zhruba 1 GB?</summary>

WoW Imito obsahuje software zajišťující kompatibilitu s Windows, aby hra mohla běžet na Androidu. Většinu balíčku tvoří Wine, Box64, linuxové prostředí, grafické a zvukové knihovny a soubory dotykového rozhraní. Herní soubory se instalují zvlášť. Počítej s dalším místem pro rozbalené prostředí i herního klienta. APK obsahuje také soubory spouštěče Battle.net pro WoW Forever, které tvoří značnou část stažených dat.

</details>

<details>
<summary>Proč aplikace žádá přístup ke všem souborům?</summary>

WoW Imito používá sdílené úložiště Androidu, aby našlo stávající složky WoW v telefonu nebo na SD kartě a mohlo číst, importovat či aktualizovat herní soubory. Android toto oprávnění označuje jako „Přístup ke všem souborům“, protože pokrývá víc než vybranou složku hry.

</details>

<details>
<summary>Proč Android žádá o povolení instalace z tohoto zdroje?</summary>

Aktualizátor používá správce balíčků Androidu k instalaci nových verzí WoW Imito. Pokud je k dispozici menší rozdílová aktualizace, aplikace z ní sestaví APK a před předáním Androidu ověří jeho SHA-256. Aktualizace můžeš instalovat i ručně z GitHubu.

</details>

<details>
<summary>Kam zadávám heslo do hry?</summary>

U klasických klientů se přihlašuješ na přihlašovací obrazovce herního klienta pro zvolený server. Pro WoW Forever aplikace otevře přihlašování v klientu Battle.net od Blizzardu. Samotné WoW Imito nevyžaduje vlastní účet. Pro každý komunitní server používej jedinečné heslo a nech zapnutou ochranu účtu Battle.net.

</details>

<details>
<summary>Jaké údaje se odesílají při hlášení problému?</summary>

Odeslané hlášení obsahuje diagnostické údaje, například model zařízení, verzi aplikace, herního klienta a informace o chybě, spolu s poznámkou, kterou přidáš. Služba pro příjem hlášení ho zveřejní na GitHubu jako issue. Automatická hlášení pádů jsou ve výchozím stavu vypnutá. Do poznámky neuváděj hesla ani osobní údaje.

</details>

<details>
<summary>Proč může antivirus nebo analýza pomocí AI označit APK za podezřelé?</summary>

Nástroj může upozornit na široký přístup k úložišti, instalaci aktualizací, binární součásti nebo nativní hooky. Hooky pomáhají propojit grafiku, okna a vstupy hry s Androidem. Statická analýza může upozornit na rizika, která stojí za prověření. Nedokáže ověřit veškeré chování za běhu a samotná známka rizika malware neprokazuje. Spouštěč Battle.net je příkladem proprietární součásti dodávané v binární podobě. [Informace o součástech třetích stran](../../THIRD-PARTY-NOTICES.txt)

</details>

<details>
<summary>Jak ověřím stažený soubor?</summary>

Stáhni APK ze stránky GitHub a porovnej jeho SHA-256 se souborem `SHA256SUMS.txt` ze stejného vydání. Ve Windows použij `Get-FileHash .\WoW-Imito-Public.apk -Algorithm SHA256`. Android kontroluje podpis APK a u aktualizací ověřuje, že odpovídá podpisové identitě nainstalované aplikace. Porovnání s důvěryhodným vydáním ověřuje neporušenost a původ souboru. [Vydání WoW Imito](https://github.com/MrAnonymz/WoW-Imito/releases)

</details>

</details>

<br>

> [!IMPORTANT]
> **Narazili jste na chybu? Ve WoW Imito otevřete Settings > Report problem.** Popište, co se stalo a co jste právě dělali, když se problém objevil. Aplikace do hlášení přidá údaje o zařízení a hře, které pomohou zjistit příčinu.
>
> Pro **návrhy nových funkcí nebo podporu dalšího zařízení či herního klienta** zvolte **Other** a popište, co byste chtěli přidat.
>
> Pokud WoW Imito nelze otevřít, [vytvořte hlášení na GitHubu](https://github.com/MrAnonymz/WoW-Imito/issues/new/choose) a uveďte model zařízení, verzi Androidu, verzi aplikace a zobrazenou chybu.

## Jak začít hrát

**Je vyžadován Android 12 nebo novější, 4 GB RAM, procesor ARM64, GPU s podporou Vulkanu (funguje také přes OpenGL, ale s nižším výkonem) a 64bitový Android. Forever vyžaduje alespoň 8 GB RAM.** Herní soubory ani účty na serverech nejsou součástí aplikace.

1. Nainstalujte WoW Imito a otevřete jej.
2. Zkopírujte kompletního klienta požadovaného vaším serverem do interního úložiště nebo na SD kartu, případně stáhněte ZIP přes **Game files**. Pro **Forever** jej vyberte v seznamu klientů; přihlášení, stahování a aktualizace zajišťuje oficiální Battle.net. První nastavení může trvat několik minut.
3. Vyberte nalezeného klienta a po výzvě potvrďte adresu jeho serveru. Přes **Game files** můžete složku vybrat ručně; server změníte v **Settings > Set realm**.
4. Klepněte na **PLAY**, přihlaste se a vyberte svou postavu.

<br>

<h3 align="center">Návod k nastavení WoW Imito (video)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=8TMx93QF6KE">
    <img src="https://i.ytimg.com/vi/8TMx93QF6KE/maxresdefault.jpg" alt="Návod k nastavení WoW Imito (video)" width="720">
  </a>
</p>

<br>

Aktualizace aplikace se nabízejí automaticky a využívají menší rozdílové balíčky, pokud jsou dostupné. Pro automatické stahování a instalaci zapněte **Options > Support > Automatically update WoW Imito**; Android může stále vyžadovat oprávnění nebo potvrzení. Klepnutím na název či verzi aplikace ve spouštěči zobrazíte poznámky k vydání i bez připojení k internetu.

<details>
<summary><strong>Hardware a úložiště</strong></summary>

Pro klasické klienty doporučujeme jako výchozí úroveň **výkon na úrovni čipu Snapdragon 640 a 4 GB RAM**. Podpora grafiky i výkon se liší podle zařízení.

| Klient | Doporučené volné místo před instalací |
| --- | --- |
| Vanilla / TBC | 8 GB / 12 GB |
| Standardní WotLK | 22 GB |
| Wrath Rebuffed | 30 GB |
| Komunitní klient CoA / Descension | 50 GB |

Potřebné místo se liší podle klienta a aktualizací. Použijte úplného klienta požadovaného vaším serverem, připojení k internetu a vlastní účet.

</details>

## Funkce a ovládání

<br>

<h3 align="center">Funkce Imito Touch UI (video)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=hhpCpuW05fU">
    <img src="https://i.ytimg.com/vi/hhpCpuW05fU/maxresdefault.jpg" alt="Funkce Imito Touch UI (video)" width="720">
  </a>
</p>

<br>

- **Imito Touch UI:** ovládací prvky lze přesouvat a měnit jejich velikost; chat lze připnout. Ovládání se naučíte v **Menu > Touch UI > Show tutorial**; **Save & reload** uloží vaše rozložení.
- **Herní ovladače a addony:** ConsolePort a volitelné addony, jejichž dostupnost závisí na herním klientovi; podrobnosti o nastavení najdete níže.
- **Handheldy se dvěma displeji:** průběžně aktualizovaná minimapa, chat, úkoly a informace o hráči a cíli na samostatném displeji. Zapněte **Options > Controller > Second-screen controls**; k opětovnému připojení použijte **Displays**. K dispozici je také zobrazení touchpadu a klávesnice.
- **Možnosti výkonu:** limity ECO **30, 40, 50 nebo 60 FPS**, **Low specs** a import ovladačů Vulkan pro Android (**.zip / .wcp**) pro klasické klienty v **Options > Graphics > Graphics driver**. Aplikace ovladač před použitím zkontroluje. Výchozí volbou zůstává **Automatic**.
- **Jazyky:** angličtina, němčina, čeština, polština, ruština, italština, španělština, zjednodušená čínština, japonština, turečtina a arabština. **Options > Game > Language** mění jazyk aplikace, Touch UI i offline poznámek k vydání. Výchozím jazykem je angličtina; překlady vytvořené s pomocí AI mohou obsahovat chyby — prosíme o jejich nahlášení.

> [!TIP]
> **Pro Forever důrazně doporučujeme ECO 30–40 FPS**, aby se snížilo zatížení CPU/GPU a teploty. Výkon závisí na zařízení, nastavení a herní scéně.

<a name="compatibility"></a>

## Podporovaní klienti a zařízení

<details>
<summary><strong>Podporovaní a otestovaní klienti</strong></summary>

| Klient | Ověření ve hře | Aktualizace hry |
| :--- | :--- | :--- |
| **World of Warcraft - Forever (8 GB+ RAM)** | ✅ Otestováno | Oficiální přihlášení, stahování a aktualizace přes Battle.net |
| **WoW Vanilla 1.12.1** | ✅ Otestováno na místním testovacím serveru | Použijte obvyklý způsob aktualizace svého serveru |
| **The Burning Crusade 2.4.3** | ✅ Otestováno na místním testovacím serveru | Použijte obvyklý způsob aktualizace svého serveru |
| **Wrath of the Lich King 3.3.5a** | ✅ Otestováno | Použijte obvyklý způsob aktualizace svého serveru |
| **Warmane WotLK 3.3.5a** | ✅ Otestováno | Použijte obvyklý způsob aktualizace svého serveru |
| **[Komunitní klient CoA / Descension](https://coa-development.org/)** | ✅ Otestováno na místním testovacím serveru | Aktualizace přímo ve WoW Imito |
| **[Wrath Rebuffed](https://whitemane.gg/en)** | ✅ Otestováno | Aktualizace přímo ve WoW Imito |
| **[Project Epoch Reborn (3.3.5a)](https://project-epoch.org/)** | ✅ Otestováno | Aktualizace přímo ve WoW Imito |
| **Grimfall (3.3.5a)** | ✅ Otestováno | Aktualizace přímo ve WoW Imito |
| **OctoWoW (Vanilla)** | ✅ Otestováno ve hře | Aktualizace přímo ve WoW Imito |
| **Triumvirate (3.3.5a)** | ✅ Otestováno ve hře | Aktualizace přímo ve WoW Imito |

Použijte úplného klienta svého serveru. Položka CoA označuje komunitní distribuci, nikoli potvrzený test oficiální služby Ascension.

Podporované aktualizace hry spustíte přes **PLAY** nebo **Settings > Update [client name]**. Standardní Vanilla, TBC a Wrath používají způsob aktualizace vašeho serveru. Pro lepší výkon Rebuffed vyzkoušejte **Settings > Text rendering > Original WoW**.

</details>

<details>
<summary><strong>Podporovaná a ověřená zařízení</strong></summary>

Zaškrtnutí znamená úspěšné ověření ve hře, nikoli záruku konkrétních FPS. Fungovat mohou i další zařízení.

| Zařízení | Potvrzená funkčnost |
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

[Potvrďte funkčnost svého zařízení](https://github.com/MrAnonymz/WoW-Imito/issues/new?template=device-confirmation.yml) a pomozte tento seznam rozšířit. Funkčnost Pixel 10 Pro XL byla potvrzena s vlastním grafickým nastavením daného hráče.

</details>

<details>
<summary><strong>Měření FPS</strong></summary>

**Klasičtí klienti — [1.4.1](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.4.1), HD 1280 × 720, nízké grafické nastavení. Při stání / pohybu kamery:**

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

**Forever — [1.5.0](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.5.0), HD, nízké grafické nastavení, měřítko vykreslování 85%, ECO vypnuto:**

| Klient | S26 při stání | S26 při pohybu kamery |
| --- | ---: | ---: |
| World of Warcraft - Forever | 46.0 FPS | 55.9 FPS |

Výsledky se liší podle hardwaru, grafického nastavení, addonů, složitosti scény a teploty.

</details>

<details>
<summary><strong>Addony a nastavení ovladače</strong></summary>

Volitelné addony jsou **ve výchozím nastavení vypnuté**; zapnete je přes **AddOns** na obrazovce výběru postavy. Dostupnost závisí na klientovi:

**Bagnon, ConsolePort, LoseControl, NotPlater, OmniCC, Titan Panel, Immersion, AtlasLoot Enhanced, GearScoreLite, Deadly Boss Mods, SexyMap a X-Perl UnitFrames.**

**MoveAnything** a **MinimapButtonBag** jsou **ve výchozím nastavení zapnuté**. Po změně addonů během hraní použijte **/reload**.

Ve Wrath zvolte **Imito Touch UI** nebo **ConsolePort** a ponechte zapnutý **WoW Imito Input**. Připojení ovladače tuto volbu nemění. Původní Vanilla a TBC nabízejí volitelný **ConsolePort Legacy**; pro návrat k Touch UI jej vypněte a znovu načtěte rozhraní.

</details>

## Snímky ze hry

![Hraní WoW Imito](../../assets/screenshots/gameplay-01.png)

![Dialog úkolu ve WoW Imito](../../assets/screenshots/gameplay-02.png)

![Inventář ve WoW Imito](../../assets/screenshots/gameplay-03.png)


---

Projekt spravuje **Mr Anonymz**. Neoficiální komunitní projekt, který není spojen se společností Blizzard Entertainment ani s uvedenými servery. [Poděkování třetím stranám a licence](../../THIRD-PARTY-NOTICES.txt) · [Autoři log](../../assets/clients/CREDITS.txt).
