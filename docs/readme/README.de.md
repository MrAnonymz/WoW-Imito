<p align="center"><a href="../../README.md">English</a> · <a href="README.de.md">Deutsch</a> · <a href="README.cs.md">Čeština</a> · <a href="README.pl.md">Polski</a> · <a href="README.ru.md">Русский</a> · <a href="README.it.md">Italiano</a> · <a href="README.es.md">Español</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.ja.md">日本語</a> · <a href="README.tr.md">Türkçe</a> · <a href="README.ar.md">العربية</a></p>

<h3 align="center">☕ Entwicklung unterstützen</h3>

<p align="center">Wenn dir WoW Imito gefällt, kannst du helfen, die Entwicklung fortzuführen: <strong><a href="https://buymeacoffee.com/mranonymz">Buy Me a Coffee</a></strong> · <strong><a href="https://buy.stripe.com/fZu7sM8Gm4UA2XGaOIbII01">Über Stripe spenden</a></strong></p>

<table align="center">
  <tbody><tr>
    <td align="center"><img width="180" height="180" alt="QR-Code zum Spenden" src="https://github.com/user-attachments/assets/03e67232-7b00-475d-a5e5-cfd65cc6d4d7" /></td>
    <td align="center"><img width="158" height="180" alt="QR" src="https://github.com/user-attachments/assets/5fa4f4ed-4d05-4425-9198-6bd32894773e" /></td>
  </tr></tbody>
</table>

<h3 align="center">Dank an die Unterstützer</h3>

<p align="center">Danke, dass du WoW Imito unterstützt! Ein guter Milchkaffee macht das Beheben von Fehlern etwas angenehmer und etwas weniger stressig.</p>

<table align="center">
  <thead><tr><th>Unterstützer</th></tr></thead>
  <tbody><tr><td><strong>Amunkyinatuxedo9</strong></td></tr></tbody>
</table>










![WoW Imito — Dein Azeroth. Überall.](../../assets/wow-imito-banner.jpg)

<h1 align="center">WoW Imito</h1>

<h3 align="center">Dein Azeroth. Dein Charakter. Jetzt auf Android.</h3>

Starte originale und angepasste **World of Warcraft**-Clients auf Android-Smartphones, Tablets und Handhelds — einschließlich **WoW Forever mit Anmeldung und Updates über das offizielle Battle.net**. Nutze **Imito Touch UI oder einen Controller**. Auf Handhelds mit zwei Bildschirmen steht dir ein **Live-HUD auf dem zweiten Bildschirm** zur Verfügung. Unter den [unterstützten Clients](#compatibility) findest du Vanilla, TBC, WotLK und serverspezifische Versionen. Während des Spielens brauchst du keinen PC.






**[APK herunterladen](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Neueste Versionshinweise](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Alle Versionen](https://github.com/MrAnonymz/WoW-Imito/releases)**

<br>

<!-- community -->
## Quellcode und Beiträge

Du möchtest den Joystick verbessern oder eine Übersetzung korrigieren? Erstelle einen Fork, baue eine separate Entwicklungs-APK und sende einen Pull Request. Die Community-Version zeigt Diagnosedaten lokal an. Die Lizenz beschränkt die Weitergabe von eigenem Projektcode. Lizenzen Dritter gelten weiterhin.

**[Quellcode](../../community/)** · **[Bauanleitung](../../BUILDING.md)** · **[Mitmachen](../../CONTRIBUTING.md)** · **[Lizenz](../../LICENSE.md)**

<br>

<a name="faq"></a>
<details>
<summary><strong>FAQ — Download, Anmeldung und Sicherheit</strong></summary>

<details>
<summary>Warum ist die APK etwa 1 GB groß?</summary>

WoW Imito enthält die Windows-Kompatibilitätssoftware, die WoW auf Android ausführt. Wine, Box64, die Linux-Laufzeitumgebung, Grafik- und Audiobibliotheken sowie die Dateien für die Touch-Oberfläche machen den größten Teil des Pakets aus. Die Spieldateien werden separat installiert. Plane zusätzlichen Speicherplatz für die entpackte Laufzeitumgebung und deinen Spielclient ein. Die APK enthält außerdem die Dateien des Battle.net-Launchers für WoW Forever, die einen erheblichen Teil des Downloads ausmachen.

</details>

<details>
<summary>Warum fordert die App Zugriff auf alle Dateien an?</summary>

WoW Imito greift auf den gemeinsam genutzten Android-Speicher zu, um vorhandene WoW-Ordner auf dem Gerät oder der SD-Karte zu finden und Spieldateien zu lesen, zu importieren oder zu aktualisieren. Android nennt das „Zugriff auf alle Dateien“, da die Berechtigung über den ausgewählten Spielordner hinausgeht.

</details>

<details>
<summary>Warum fragt Android, ob Installationen aus dieser Quelle erlaubt sind?</summary>

Die Update-Funktion nutzt den Android-Paketinstaller, um neue Versionen von WoW Imito zu installieren. Ist ein kleineres Delta-Update verfügbar, setzt die App daraus die APK zusammen und prüft vor der Übergabe an Android deren SHA-256-Prüfsumme. Du kannst Updates auch manuell von GitHub installieren.

</details>

<details>
<summary>Wo gebe ich mein Spielpasswort ein?</summary>

Bei klassischen Clients meldest du dich im Anmeldebildschirm des Spielclients für deinen gewählten Realm an. Für WoW Forever öffnet die App den Battle.net-Launcher von Blizzard zur Anmeldung. WoW Imito selbst erfordert kein eigenes Konto. Verwende für jeden Community-Realm ein eigenes Passwort und lass den Schutz deines Battle.net-Kontos aktiviert.

</details>

<details>
<summary>Welche Daten werden bei einer Problemmeldung gesendet?</summary>

Eine gesendete Meldung enthält Diagnoseinformationen wie Gerätemodell, App-Version, Spielclient und Angaben zum Fehler sowie deine Anmerkung. Der Meldedienst der App erstellt daraus ein öffentliches GitHub-Issue. Automatische Absturzmeldungen sind standardmäßig deaktiviert. Trage keine Passwörter oder persönlichen Daten in die Anmerkung ein.

</details>

<details>
<summary>Warum melden Virenscanner oder KI-Analysen die APK möglicherweise als auffällig?</summary>

Ein Scanner kann den weitreichenden Speicherzugriff, die Update-Installation, einzelne Binärkomponenten oder native Hooks beanstanden. Die Hooks verbinden Grafik, Fenster und Eingaben des Spiels mit Android. Eine statische Analyse kann auf prüfenswerte Risiken hinweisen. Sie kann jedoch das Laufzeitverhalten nicht vollständig überprüfen. Eine Risikoeinstufung allein beweist keine Schadsoftware. Der Battle.net-Launcher ist ein Beispiel für eine proprietäre Komponente, die als Binärdatei ausgeliefert wird. [Hinweise zu Drittanbietern](../../THIRD-PARTY-NOTICES.txt)

</details>

<details>
<summary>Wie überprüfe ich den Download?</summary>

Lade die APK unter GitHub herunter und vergleiche ihren SHA-256-Wert mit `SHA256SUMS.txt` aus derselben Veröffentlichung. Verwende unter Windows `Get-FileHash .\WoW-Imito-Public.apk -Algorithm SHA256`. Android prüft die APK-Signatur und kontrolliert bei Updates, ob dieselbe Signieridentität wie bei der installierten App vorliegt. Der Abgleich mit einer vertrauenswürdigen Veröffentlichung bestätigt Unversehrtheit und Herkunft. [WoW Imito Releases](https://github.com/MrAnonymz/WoW-Imito/releases)

</details>

</details>

<br>

> [!IMPORTANT]
> **Einen Fehler gefunden? Öffne Settings > Report problem in WoW Imito.** Beschreibe, was passiert ist und was du gerade getan hast, als das Problem auftrat. Die App fügt dem Bericht Geräte- und Spieldaten hinzu, um die Suche nach der Ursache zu erleichtern.
>
> Für **Funktionswünsche oder die Unterstützung eines weiteren Geräts oder Spielclients** wähle **Other** und beschreibe, was du dir wünschst.
>
> Wenn sich WoW Imito nicht öffnen lässt, [erstelle ein GitHub-Issue](https://github.com/MrAnonymz/WoW-Imito/issues/new/choose) und gib dein Gerätemodell, die Android-Version, die App-Version und den angezeigten Fehler an.

## Losspielen

**Vorausgesetzt werden Android 12+, 4 GB RAM, ein ARM64-Prozessor, eine GPU mit Vulkan-Unterstützung (OpenGL funktioniert ebenfalls, bietet aber weniger Leistung) und ein 64-Bit-Android-System. Forever benötigt mindestens 8 GB RAM.** Spieldateien und Serverkonten sind nicht enthalten.

1. Installiere WoW Imito und öffne die App.
2. Kopiere den vollständigen Client, den dein Server voraussetzt, in den internen Speicher oder auf eine SD-Karte, oder lade über **Game files** eine ZIP-Datei herunter. Für **Forever** wählst du den Eintrag in der Clientliste aus; das offizielle Battle.net übernimmt Anmeldung, Downloads und Updates. Die erste Einrichtung kann einige Minuten dauern.
3. Wähle den erkannten Client aus und bestätige die Serveradresse, wenn du dazu aufgefordert wirst. Mit **Game files** wählst du einen Ordner manuell aus; unter **Settings > Set realm** wechselst du den Server.
4. Tippe auf **PLAY**, melde dich an und wähle deinen Charakter.

<br>

<h3 align="center">Einrichtung von WoW Imito (Video)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=8TMx93QF6KE">
    <img src="https://i.ytimg.com/vi/8TMx93QF6KE/maxresdefault.jpg" alt="Einrichtung von WoW Imito (Video)" width="720">
  </a>
</p>

<br>

App-Updates werden automatisch angeboten. Falls verfügbar, werden kleinere Delta-Downloads verwendet. Aktiviere **Options > Support > Automatically update WoW Imito**, um Updates automatisch herunterzuladen und zu installieren; Android kann dennoch eine Berechtigung oder Bestätigung verlangen. Tippe im Launcher auf den Namen oder die Version der App, um die Versionshinweise offline zu lesen.

<details>
<summary><strong>Hardware und Speicherplatz</strong></summary>

**Leistung auf dem Niveau eines Snapdragon 640 und 4 GB RAM** sind empfohlene Ausgangspunkte für klassische Clients. Grafikunterstützung und Leistung unterscheiden sich je nach Gerät.

| Client | Empfohlener freier Speicherplatz vor der Installation |
| --- | --- |
| Vanilla / TBC | 8 GB / 12 GB |
| Standard-WotLK | 22 GB |
| Wrath Rebuffed | 30 GB |
| CoA / Descension Community-Client | 50 GB |

Der Speicherbedarf hängt vom Client und den Updates ab. Verwende den vollständigen Client, den dein Server voraussetzt, eine Internetverbindung und dein eigenes Konto.

</details>

## Funktionen und Steuerung

<br>

<h3 align="center">Funktionen von Imito Touch UI (Video)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=hhpCpuW05fU">
    <img src="https://i.ytimg.com/vi/hhpCpuW05fU/maxresdefault.jpg" alt="Funktionen von Imito Touch UI (Video)" width="720">
  </a>
</p>

<br>

- **Imito Touch UI:** verschiebbare und skalierbare Bedienelemente sowie ein anheftbarer Chat. Unter **Menu > Touch UI > Show tutorial** lernst du die Steuerung kennen; **Save & reload** speichert deine Anordnung.
- **Controller und Addons:** ConsolePort und optionale Addons, deren Verfügbarkeit vom Spielclient abhängt; Einzelheiten zur Einrichtung findest du weiter unten.
- **Handhelds mit zwei Bildschirmen:** Live-Minimap, Chat, Quests sowie Spieler- und Zielinformationen auf einem separaten Bildschirm. Aktiviere **Options > Controller > Second-screen controls**; mit **Displays** stellst du die Verbindung erneut her. Trackpad- und Tastaturansichten sind ebenfalls verfügbar.
- **Leistungsoptionen:** ECO-Limits von **30, 40, 50 oder 60 FPS**, **Low specs** sowie der Import von Android-Vulkan-Treibern (**.zip / .wcp**) unter **Options > Graphics > Graphics driver** für klassische Clients. Die App prüft den Treiber, bevor sie ihn anwendet. **Automatic** bleibt die Standardeinstellung.
- **Sprachen:** Englisch, Deutsch, Tschechisch, Polnisch, Russisch, Italienisch, Spanisch, vereinfachtes Chinesisch, Japanisch, Türkisch und Arabisch. **Options > Game > Language** ändert die Sprache der App, der Touch UI und der offline verfügbaren Versionshinweise. Englisch ist voreingestellt; die mit KI-Unterstützung erstellten Übersetzungen können Fehler enthalten — bitte melde sie.

> [!TIP]
> **Für Forever wird ECO mit 30–40 FPS dringend empfohlen**, um CPU-/GPU-Last und Temperaturen zu senken. Die Leistung hängt von deinem Gerät, den Einstellungen und der Szene ab.

<a name="compatibility"></a>

## Unterstützte Clients und Geräte

<details>
<summary><strong>Unterstützte und getestete Clients</strong></summary>

| Client | Tests im Spiel | Spielupdates |
| :--- | :--- | :--- |
| **World of Warcraft - Forever (8 GB+ RAM)** | ✅ Getestet | Anmeldung, Downloads und Updates über das offizielle Battle.net |
| **WoW Vanilla 1.12.1** | ✅ Auf einem lokalen Testserver getestet | Verwende die übliche Updatemethode deines Servers |
| **The Burning Crusade 2.4.3** | ✅ Auf einem lokalen Testserver getestet | Verwende die übliche Updatemethode deines Servers |
| **Wrath of the Lich King 3.3.5a** | ✅ Getestet | Verwende die übliche Updatemethode deines Servers |
| **Warmane WotLK 3.3.5a** | ✅ Getestet | Verwende die übliche Updatemethode deines Servers |
| **[CoA / Descension Community-Client](https://coa-development.org/)** | ✅ Auf einem lokalen Testserver getestet | Direkte Updates in WoW Imito |
| **[Wrath Rebuffed](https://whitemane.gg/en)** | ✅ Getestet | Direkte Updates in WoW Imito |
| **[Project Epoch Reborn (3.3.5a)](https://project-epoch.org/)** | ✅ Getestet | Direkte Updates in WoW Imito |
| **Grimfall (3.3.5a)** | ✅ Getestet | Direkte Updates in WoW Imito |
| **OctoWoW (Vanilla)** | ✅ Im Spiel getestet | Direkte Updates in WoW Imito |
| **Triumvirate (3.3.5a)** | ✅ Im Spiel getestet | Direkte Updates in WoW Imito |

Verwende den vollständigen Client deines Servers. Der CoA-Eintrag bezieht sich auf die Community-Distribution und ist keine Bestätigung eines Tests des offiziellen Ascension-Dienstes.

Für unterstützte Spielupdates verwendest du **PLAY** oder **Settings > Update [client name]**. Standard-Versionen von Vanilla, TBC und Wrath verwenden die Updatemethode deines Servers. Für die Leistung von Rebuffed kannst du **Settings > Text rendering > Original WoW** ausprobieren.

</details>

<details>
<summary><strong>Unterstützte und bestätigte Geräte</strong></summary>

Häkchen kennzeichnen erfolgreiche Tests im Spiel, keine garantierten FPS. Auch andere Geräte können funktionieren.

| Gerät | Funktion bestätigt |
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

[Bestätige dein Gerät](https://github.com/MrAnonymz/WoW-Imito/issues/new?template=device-confirmation.yml), damit diese Liste weiter wächst. Die Bestätigung für das Pixel 10 Pro XL erfolgte mit den individuellen Grafikeinstellungen des Spielers.

</details>

<details>
<summary><strong>FPS-Messungen</strong></summary>

**Klassische Clients — [1.4.1](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.4.1), HD 1280 × 720, Grafikeinstellung Low. Im Stand / bei Kamerabewegung:**

| Client | S21 | S26 |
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

**Forever — [1.5.0](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.5.0), HD, Grafikeinstellung Low, 85% Renderskalierung, ECO aus:**

| Client | S26 im Stand | S26 bei Kamerabewegung |
| --- | ---: | ---: |
| World of Warcraft - Forever | 46.0 FPS | 55.9 FPS |

Die Ergebnisse variieren je nach Hardware, Grafikeinstellungen, Addons, Szenenkomplexität und Temperatur.

</details>

<details>
<summary><strong>Addons und Controller-Einrichtung</strong></summary>

Optionale Addons sind **standardmäßig AUS**; aktiviere sie über **AddOns** in der Charakterauswahl. Die Verfügbarkeit hängt vom Client ab:

**Bagnon, ConsolePort, LoseControl, NotPlater, OmniCC, Titan Panel, Immersion, AtlasLoot Enhanced, GearScoreLite, Deadly Boss Mods, SexyMap und X-Perl UnitFrames.**

**MoveAnything** und **MinimapButtonBag** sind **standardmäßig EIN**. Verwende **/reload**, nachdem du Addons im Spiel geändert hast.

Wähle in Wrath **Imito Touch UI** oder **ConsolePort** und lasse **WoW Imito Input** aktiviert. Das Anschließen eines Controllers ändert diese Auswahl nicht. Die ursprünglichen Vanilla- und TBC-Clients bieten optional **ConsolePort Legacy**; deaktiviere es und lade die Benutzeroberfläche neu, um zur Touch UI zurückzukehren.

</details>

## Screenshots aus dem Spiel

![WoW Imito im Spiel](../../assets/screenshots/gameplay-01.png)

![Questdialog in WoW Imito](../../assets/screenshots/gameplay-02.png)

![Inventar in WoW Imito](../../assets/screenshots/gameplay-03.png)


---

Betreut von **Mr Anonymz**. Inoffizielles Community-Projekt, das weder mit Blizzard Entertainment noch mit den aufgeführten Servern verbunden ist. [Mitwirkende und Lizenzen von Drittanbietern](../../THIRD-PARTY-NOTICES.txt) · [Logo-Nachweise](../../assets/clients/CREDITS.txt).
