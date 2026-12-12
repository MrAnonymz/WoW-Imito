<p align="center"><a href="../../README.md">English</a> · <a href="README.de.md">Deutsch</a> · <a href="README.cs.md">Čeština</a> · <a href="README.pl.md">Polski</a> · <a href="README.ru.md">Русский</a> · <a href="README.it.md">Italiano</a> · <a href="README.es.md">Español</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.ja.md">日本語</a> · <a href="README.tr.md">Türkçe</a> · <a href="README.ar.md">العربية</a></p>

<h3 align="center">☕ Sostieni lo sviluppo</h3>

<p align="center">Se ti piace WoW Imito, puoi contribuire a portare avanti lo sviluppo: <strong><a href="https://buymeacoffee.com/mranonymz">Buy Me a Coffee</a></strong> · <strong><a href="https://buy.stripe.com/fZu7sM8Gm4UA2XGaOIbII01">Dona tramite Stripe</a></strong></p>

<table align="center">
  <tbody><tr>
    <td align="center"><img width="180" height="180" alt="Codice QR per le donazioni" src="https://github.com/user-attachments/assets/03e67232-7b00-475d-a5e5-cfd65cc6d4d7" /></td>
    <td align="center"><img width="158" height="180" alt="QR" src="https://github.com/user-attachments/assets/5fa4f4ed-4d05-4425-9198-6bd32894773e" /></td>
  </tr></tbody>
</table>

<h3 align="center">Ringraziamenti ai sostenitori</h3>

<p align="center">Grazie per il sostegno a WoW Imito! Un buon caffellatte rende la correzione dei bug un po’ più piacevole e un po’ meno stressante.</p>

<table align="center">
  <thead><tr><th>Sostenitore</th></tr></thead>
  <tbody><tr><td><strong>Amunkyinatuxedo9</strong></td></tr></tbody>
</table>










![WoW Imito — Il tuo Azeroth. Ovunque.](../../assets/wow-imito-banner.jpg)

<h1 align="center">WoW Imito</h1>

<h3 align="center">Il tuo Azeroth. Il tuo personaggio. Ora su Android.</h3>

Esegui client originali e personalizzati di **World of Warcraft** su telefoni, tablet e console portatili Android, incluso **WoW Forever con accesso e aggiornamenti tramite il Battle.net ufficiale**. Usa **Imito Touch UI o un controller**. Sulle console portatili a doppio schermo è disponibile anche un **HUD in tempo reale sullo schermo secondario**. Consulta i [client supportati](#compatibility) per Vanilla, TBC, WotLK e le versioni specifiche dei server. Non serve un PC mentre giochi.






**[Scarica l’APK](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Note dell’ultimo aggiornamento](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Tutte le versioni](https://github.com/MrAnonymz/WoW-Imito/releases)**

<br>

<!-- community -->
## Codice sorgente e contributi

Vuoi correggere un problema del joystick o migliorare una traduzione? Crea un fork, compila un APK di sviluppo separato e invia una pull request. La versione della community mostra i dati diagnostici in anteprima sul dispositivo. La licenza limita la ridistribuzione del codice originale del progetto. Le licenze di terze parti restano valide.

**[Codice](../../community/)** · **[Compilazione](../../BUILDING.md)** · **[Contribuisci](../../CONTRIBUTING.md)** · **[Licenza](../../LICENSE.md)**

<br>

<a name="faq"></a>
<details>
<summary><strong>FAQ — Download, accesso e sicurezza</strong></summary>

<details>
<summary>Perché l’APK è grande circa 1 GB?</summary>

WoW Imito include il software di compatibilità con Windows necessario per eseguire WoW su Android. Wine, Box64, l’ambiente Linux, le librerie grafiche e audio e i file dell’interfaccia touch occupano la maggior parte del pacchetto. I file di gioco si installano separatamente. Prevedi spazio aggiuntivo per l’ambiente estratto e il client di gioco. L’APK include anche i file del launcher Battle.net per WoW Forever, che rappresentano una parte considerevole del download.

</details>

<details>
<summary>Perché l’app chiede l’accesso a tutti i file?</summary>

WoW Imito usa lo spazio di archiviazione condiviso di Android per trovare le cartelle di WoW già presenti sul dispositivo o sulla scheda SD e per leggere, importare o aggiornare i file di gioco. Android chiama questo permesso “Accesso a tutti i file” perché si estende oltre la cartella di gioco selezionata.

</details>

<details>
<summary>Perché Android chiede di consentire l’installazione da questa fonte?</summary>

Il sistema di aggiornamento dell’app usa il programma di installazione di Android per installare le nuove versioni di WoW Imito. Quando è disponibile un aggiornamento differenziale più piccolo, l’app ricostruisce l’APK e verifica il suo SHA-256 prima di passarlo ad Android. Puoi anche installare gli aggiornamenti manualmente da GitHub.

</details>

<details>
<summary>Dove inserisco la password di gioco?</summary>

Per i client classici, accedi dalla schermata di login del client per il reame scelto. Per WoW Forever, accedi dal launcher Battle.net di Blizzard, che viene aperto dall’app. WoW Imito non richiede un account separato. Usa una password diversa per ogni reame della community e mantieni attive le protezioni dell’account Battle.net.

</details>

<details>
<summary>Quali dati vengono inviati quando segnalo un problema?</summary>

La segnalazione contiene dati diagnostici, come il modello del dispositivo, la versione dell’app, il client di gioco e informazioni sull’errore, oltre alla nota che aggiungi. Il servizio di inoltro dell’app la pubblica come segnalazione pubblica su GitHub. I report automatici degli arresti anomali sono disattivati per impostazione predefinita. Evita di inserire password o dati personali nella nota.

</details>

<details>
<summary>Perché un antivirus o un’analisi IA potrebbe segnalare l’APK?</summary>

Uno scanner può segnalare l’ampio accesso ai file, l’installazione degli aggiornamenti, i componenti binari o gli hook nativi. Questi hook aiutano a collegare grafica, finestre e comandi di gioco ad Android. Un’analisi statica può indicare rischi da approfondire. Non può verificare tutto il comportamento in esecuzione e un’indicazione di rischio da sola non dimostra che l’APK sia dannoso. Il launcher Battle.net è un esempio di componente proprietario distribuito in formato binario. [Note sui componenti di terze parti](../../THIRD-PARTY-NOTICES.txt)

</details>

<details>
<summary>Come verifico il download?</summary>

Scarica l’APK dalla pagina GitHub e confronta il suo SHA-256 con `SHA256SUMS.txt` della stessa versione. Su Windows, usa `Get-FileHash .\WoW-Imito-Public.apk -Algorithm SHA256`. Android controlla la firma dell’APK e verifica che gli aggiornamenti corrispondano alla firma dell’app installata. Il confronto con una versione attendibile permette di verificare integrità e provenienza. [Versioni di WoW Imito](https://github.com/MrAnonymz/WoW-Imito/releases)

</details>

</details>

<br>

> [!IMPORTANT]
> **Hai trovato un bug? Apri Settings > Report problem in WoW Imito.** Descrivi cosa è successo e cosa stavi facendo quando si è verificato il problema. L’app include nella segnalazione informazioni sul dispositivo e sul gioco per aiutare a individuare la causa.
>
> Per **richiedere nuove funzionalità o il supporto per un altro dispositivo o client di gioco**, scegli **Other** e descrivi cosa vorresti aggiungere.
>
> Se WoW Imito non si apre, [crea una segnalazione su GitHub](https://github.com/MrAnonymz/WoW-Imito/issues/new/choose) e indica il modello del dispositivo, la versione di Android, la versione dell’app e l’errore che visualizzi.

## Inizia a giocare

**Sono necessari Android 12+, 4 GB di RAM, un processore ARM64, una GPU con supporto Vulkan (funziona anche con OpenGL, ma con prestazioni inferiori) e Android a 64 bit. Forever richiede almeno 8 GB di RAM.** I file di gioco e gli account dei server non sono inclusi.

1. Installa WoW Imito e aprilo.
2. Copia il client completo richiesto dal tuo server nella memoria interna o su una scheda SD, oppure scarica un file ZIP tramite **Game files**. Per **Forever**, selezionalo nell’elenco dei client: il Battle.net ufficiale gestisce accesso, download e aggiornamenti. La prima configurazione può richiedere alcuni minuti.
3. Seleziona il client rilevato e conferma l’indirizzo del server quando richiesto. Usa **Game files** per selezionare manualmente una cartella o **Settings > Set realm** per cambiare server.
4. Tocca **PLAY**, accedi e scegli il tuo personaggio.

<br>

<h3 align="center">Guida alla configurazione di WoW Imito (video)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=8TMx93QF6KE">
    <img src="https://i.ytimg.com/vi/8TMx93QF6KE/maxresdefault.jpg" alt="Guida alla configurazione di WoW Imito (video)" width="720">
  </a>
</p>

<br>

Gli aggiornamenti dell’app vengono proposti automaticamente e, quando disponibili, utilizzano download delta più piccoli. Attiva **Options > Support > Automatically update WoW Imito** per scaricarli e installarli automaticamente; Android potrebbe comunque richiedere un’autorizzazione o una conferma. Tocca il nome o la versione dell’app nel launcher per leggere le note degli aggiornamenti offline.

<details>
<summary><strong>Hardware e spazio di archiviazione</strong></summary>

**Prestazioni paragonabili a quelle di uno Snapdragon 640 e 4 GB di RAM** sono un punto di partenza consigliato per i client classici. Il supporto grafico e le prestazioni variano in base al dispositivo.

| Client | Spazio libero consigliato prima dell’installazione |
| --- | --- |
| Vanilla / TBC | 8 GB / 12 GB |
| WotLK standard | 22 GB |
| Wrath Rebuffed | 30 GB |
| Client della community CoA / Descension | 50 GB |

Lo spazio necessario varia in base al client e agli aggiornamenti. Usa il client completo richiesto dal tuo server, una connessione Internet e un tuo account.

</details>

## Funzionalità e comandi

<br>

<h3 align="center">Funzioni di Imito Touch UI (video)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=hhpCpuW05fU">
    <img src="https://i.ytimg.com/vi/hhpCpuW05fU/maxresdefault.jpg" alt="Funzioni di Imito Touch UI (video)" width="720">
  </a>
</p>

<br>

- **Imito Touch UI:** comandi spostabili e ridimensionabili e chat fissabile sullo schermo. Apri **Menu > Touch UI > Show tutorial** per imparare a usare i comandi; **Save & reload** salva la disposizione.
- **Controller e addon:** ConsolePort e addon opzionali, la cui disponibilità dipende dal client di gioco; i dettagli di configurazione sono riportati sotto.
- **Console portatili a doppio schermo:** minimappa, chat, missioni e informazioni su giocatore e bersaglio in tempo reale su uno schermo separato. Attiva **Options > Controller > Second-screen controls**; usa **Displays** per riconnetterti. Sono disponibili anche le viste trackpad e tastiera.
- **Opzioni per le prestazioni:** limiti ECO di **30, 40, 50 o 60 FPS**, **Low specs** e importazione di driver Vulkan Android (**.zip / .wcp**) da **Options > Graphics > Graphics driver** per i client classici. L’app verifica il driver prima di applicarlo. **Automatic** rimane l’impostazione predefinita.
- **Lingue:** inglese, tedesco, ceco, polacco, russo, italiano, spagnolo, cinese semplificato, giapponese, turco e arabo. **Options > Game > Language** cambia la lingua dell’app, della Touch UI e delle note degli aggiornamenti offline. La lingua predefinita è l’inglese; le traduzioni realizzate con l’aiuto dell’IA possono contenere errori: ti invitiamo a segnalarli.

> [!TIP]
> **Per Forever è fortemente consigliato ECO a 30–40 FPS** per ridurre il carico di CPU/GPU e le temperature. Le prestazioni dipendono dal dispositivo, dalle impostazioni e dalla scena.

<a name="compatibility"></a>

## Client e dispositivi supportati

<details>
<summary><strong>Client supportati e testati</strong></summary>

| Client | Test nel gioco | Aggiornamenti del gioco |
| :--- | :--- | :--- |
| **World of Warcraft - Forever (8 GB+ di RAM)** | ✅ Testato | Accesso, download e aggiornamenti tramite il Battle.net ufficiale |
| **WoW Vanilla 1.12.1** | ✅ Testato su un server di prova locale | Usa il metodo di aggiornamento abituale del tuo server |
| **The Burning Crusade 2.4.3** | ✅ Testato su un server di prova locale | Usa il metodo di aggiornamento abituale del tuo server |
| **Wrath of the Lich King 3.3.5a** | ✅ Testato | Usa il metodo di aggiornamento abituale del tuo server |
| **Warmane WotLK 3.3.5a** | ✅ Testato | Usa il metodo di aggiornamento abituale del tuo server |
| **[Client della community CoA / Descension](https://coa-development.org/)** | ✅ Testato su un server di prova locale | Aggiornamenti diretti in WoW Imito |
| **[Wrath Rebuffed](https://whitemane.gg/en)** | ✅ Testato | Aggiornamenti diretti in WoW Imito |
| **[Project Epoch Reborn (3.3.5a)](https://project-epoch.org/)** | ✅ Testato | Aggiornamenti diretti in WoW Imito |
| **Grimfall (3.3.5a)** | ✅ Testato | Aggiornamenti diretti in WoW Imito |
| **OctoWoW (Vanilla)** | ✅ Testato nel gioco | Aggiornamenti diretti in WoW Imito |
| **Triumvirate (3.3.5a)** | ✅ Testato nel gioco | Aggiornamenti diretti in WoW Imito |

Usa il client completo del tuo server. La voce CoA si riferisce alla distribuzione della community, non a un test confermato del servizio ufficiale Ascension.

Per gli aggiornamenti del gioco supportati, usa **PLAY** o **Settings > Update [client name]**. Vanilla, TBC e Wrath standard usano il metodo di aggiornamento del tuo server. Per le prestazioni di Rebuffed, prova **Settings > Text rendering > Original WoW**.

</details>

<details>
<summary><strong>Dispositivi supportati e confermati</strong></summary>

I segni di spunta indicano test nel gioco riusciti, non un numero di FPS garantito. Anche altri dispositivi potrebbero funzionare.

| Dispositivo | Funzionamento confermato |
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

[Conferma il tuo dispositivo](https://github.com/MrAnonymz/WoW-Imito/issues/new?template=device-confirmation.yml) per contribuire ad ampliare questo elenco. La conferma del Pixel 10 Pro XL è stata ottenuta con le impostazioni grafiche personalizzate del giocatore.

</details>

<details>
<summary><strong>Misurazioni degli FPS</strong></summary>

**Client classici — [1.4.1](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.4.1), HD 1280 × 720, grafica Low. Da fermo / movimento della telecamera:**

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

**Forever — [1.5.0](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.5.0), HD, grafica Low, scala di rendering 85%, ECO disattivato:**

| Client | S26 da fermo | S26 con movimento della telecamera |
| --- | ---: | ---: |
| World of Warcraft - Forever | 46.0 FPS | 55.9 FPS |

I risultati variano in base all’hardware, alle impostazioni grafiche, agli addon, alla complessità della scena e alla temperatura.

</details>

<details>
<summary><strong>Addon e configurazione del controller</strong></summary>

Gli addon opzionali sono **DISATTIVATI per impostazione predefinita**; attivali in **AddOns** nella schermata di selezione del personaggio. La disponibilità dipende dal client:

**Bagnon, ConsolePort, LoseControl, NotPlater, OmniCC, Titan Panel, Immersion, AtlasLoot Enhanced, GearScoreLite, Deadly Boss Mods, SexyMap e X-Perl UnitFrames.**

**MoveAnything** e **MinimapButtonBag** sono **ATTIVATI per impostazione predefinita**. Usa **/reload** dopo aver modificato gli addon nel gioco.

Su Wrath, scegli **Imito Touch UI** oppure **ConsolePort** e lascia attivo **WoW Imito Input**. Collegare un controller non modifica questa scelta. Vanilla e TBC originali offrono **ConsolePort Legacy** come opzione; disattivalo e ricarica l’interfaccia per tornare alla Touch UI.

</details>

## Schermate di gioco

![WoW Imito durante il gioco](../../assets/screenshots/gameplay-01.png)

![Dialogo di una missione in WoW Imito](../../assets/screenshots/gameplay-02.png)

![Inventario di WoW Imito](../../assets/screenshots/gameplay-03.png)


---

Progetto mantenuto da **Mr Anonymz**. Progetto non ufficiale della community, non affiliato a Blizzard Entertainment né ai server elencati. [Riconoscimenti e licenze di terze parti](../../THIRD-PARTY-NOTICES.txt) · [Riconoscimenti per i loghi](../../assets/clients/CREDITS.txt).
