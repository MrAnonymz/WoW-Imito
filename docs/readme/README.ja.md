<p align="center"><a href="../../README.md">English</a> · <a href="README.de.md">Deutsch</a> · <a href="README.cs.md">Čeština</a> · <a href="README.pl.md">Polski</a> · <a href="README.ru.md">Русский</a> · <a href="README.it.md">Italiano</a> · <a href="README.es.md">Español</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.ja.md">日本語</a> · <a href="README.tr.md">Türkçe</a> · <a href="README.ar.md">العربية</a></p>

<h3 align="center">☕ 開発を支援する</h3>

<p align="center">WoW Imito を楽しんでいただけたなら、開発の継続をご支援いただけます：<strong><a href="https://buymeacoffee.com/mranonymz">Buy Me a Coffee</a></strong> · <strong><a href="https://buy.stripe.com/fZu7sM8Gm4UA2XGaOIbII01">Stripe で寄付</a></strong></p>

<table align="center">
  <tbody><tr>
    <td align="center"><img width="180" height="180" alt="寄付用 QR コード" src="https://github.com/user-attachments/assets/03e67232-7b00-475d-a5e5-cfd65cc6d4d7" /></td>
    <td align="center"><img width="158" height="180" alt="QR" src="https://github.com/user-attachments/assets/5fa4f4ed-4d05-4425-9198-6bd32894773e" /></td>
  </tr></tbody>
</table>

<h3 align="center">支援者の皆さまへ</h3>

<p align="center">WoW Imito をご支援いただき、ありがとうございます！おいしいラテがあると、不具合の修正も少し楽しく、少し気楽になります。</p>

<table align="center">
  <thead><tr><th>支援者</th></tr></thead>
  <tbody><tr><td><strong>Amunkyinatuxedo9</strong></td></tr></tbody>
</table>










![WoW Imito — あなたのアゼロスを、どこへでも。](../../assets/wow-imito-banner.jpg)

<h1 align="center">WoW Imito</h1>

<h3 align="center">あなたのアゼロス。あなたのキャラクター。今度は Android で。</h3>

Android のスマートフォン、タブレット、携帯型ゲーム機で、オリジナル版やカスタム版の **World of Warcraft** クライアントを実行できます。**公式 Battle.net でログインやアップデートを行う WoW Forever** にも対応しています。**Imito Touch UI またはコントローラー**で操作でき、2 画面の携帯型ゲーム機では**第 2 画面の HUD** に情報をリアルタイムで表示できます。Vanilla、TBC、WotLK、各サーバー専用のバージョンについては、[対応クライアント](#compatibility)をご覧ください。プレイ中に PC は必要ありません。






**[APK をダウンロード](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[最新のパッチノート](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[すべてのリリース](https://github.com/MrAnonymz/WoW-Imito/releases)**

<br>

<!-- community -->
## ソースコードと開発への参加

ジョイスティックの不具合を修正したり、翻訳を改善したりできます。リポジトリをフォークし、開発用 APK を別にビルドしてプルリクエストを送ってください。コミュニティ版では端末上で診断情報を確認できます。プロジェクト独自のコードの再配布には制限があります。第三者のライセンスは引き続き適用されます。

**[コード](../../community/)** · **[ビルド手順](../../BUILDING.md)** · **[参加方法](../../CONTRIBUTING.md)** · **[ライセンス](../../LICENSE.md)**

<br>

<a name="faq"></a>
<details>
<summary><strong>FAQ — ダウンロード・ログイン・セキュリティ</strong></summary>

<details>
<summary>APK が約 1 GB あるのはなぜですか？</summary>

WoW Imito には、Android で WoW を動かすための Windows 互換ソフトウェアが含まれています。Wine、Box64、Linux ランタイム、グラフィックスと音声のライブラリ、タッチ UI の素材がパッケージの大部分を占めます。ゲームファイルは別途インストールします。展開したランタイムとゲームクライアント用の空き容量も確保してください。 WoW Forever 用の Battle.net ランチャーファイルも APK に含まれ、ダウンロード容量のかなりの部分を占めます。

</details>

<details>
<summary>なぜ「すべてのファイルへのアクセス」を求められますか？</summary>

WoW Imito は Android の共有ストレージを使い、端末や SD カードにある WoW フォルダーを検索し、ゲームファイルの読み込み、取り込み、更新を行います。選択したゲームフォルダー以外にも及ぶ権限のため、Android では「すべてのファイルへのアクセス」と表示されます。

</details>

<details>
<summary>なぜ Android はこの提供元からのインストールを許可するよう求めますか？</summary>

アプリ内のアップデーターは、Android のパッケージインストーラーを使って WoW Imito の新バージョンをインストールします。容量の小さい差分更新がある場合は、APK を再構成し、Android に渡す前に SHA-256 を確認します。GitHub から更新をダウンロードして手動でインストールすることもできます。

</details>

<details>
<summary>ゲームのパスワードはどこに入力しますか？</summary>

クラシッククライアントでは、選択したレルムのゲームクライアントのログイン画面を使います。WoW Forever では、アプリが開く Blizzard の Battle.net ランチャーでログインします。WoW Imito 専用のアカウントを作る必要はありません。コミュニティレルムごとに異なるパスワードを使用し、Battle.net のアカウント保護を有効にしておいてください。

</details>

<details>
<summary>問題を報告すると、どのデータが送信されますか？</summary>

報告には、端末モデル、アプリのバージョン、ゲームクライアント、不具合の情報などの診断データと、入力したメモが含まれます。アプリの報告中継サービスを経由して、公開の GitHub Issue として投稿されます。クラッシュの自動報告は初期設定で無効です。メモにパスワードや個人情報を書かないでください。

</details>

<details>
<summary>ウイルス対策ソフトや AI 分析が APK に警告を出すのはなぜですか？</summary>

広範なストレージアクセス、更新インストーラー、バイナリコンポーネント、ネイティブフックなどが検出対象になる場合があります。ネイティブフックは、ゲームの描画、ウィンドウ、入力を Android と連携させるために使われます。静的解析は確認すべきリスクを見つける手段です。動作中のすべての挙動を検証できるわけではなく、リスクの指摘だけで悪意のある APK とは判断できません。 Battle.net ランチャーは、バイナリ形式で配布されるプロプライエタリなコンポーネントの一例です。 [サードパーティーコンポーネントに関する通知](../../THIRD-PARTY-NOTICES.txt)

</details>

<details>
<summary>ダウンロードしたファイルを確認するには？</summary>

GitHub から APK をダウンロードし、SHA-256 を同じリリースの `SHA256SUMS.txt` と照合してください。Windows では `Get-FileHash .\WoW-Imito-Public.apk -Algorithm SHA256` を使えます。Android は APK の署名を検証し、更新の署名元がインストール済みアプリと一致することを確認します。信頼できるリリースと照合すれば、ファイルの完全性と配布元を確認できます。 [WoW Imito のリリース](https://github.com/MrAnonymz/WoW-Imito/releases)

</details>

</details>

<br>

> [!IMPORTANT]
> **不具合が見つかったら、WoW Imito の Settings > Report problem を開いてください。** 何が起きたか、そのとき何をしていたかを記入してください。原因の調査に役立つよう、アプリがデバイスとゲームの情報を報告に添付します。
>
> **新機能や、ほかのデバイス・ゲームクライアントへの対応を要望する場合**は、**Other** を選び、追加してほしい内容を記入してください。
>
> WoW Imito が開かない場合は、[GitHub で issue を作成](https://github.com/MrAnonymz/WoW-Imito/issues/new/choose)し、デバイスの機種名、Android のバージョン、アプリのバージョン、表示されるエラーを記載してください。

## プレイを始める

**Android 12 以降、4 GB の RAM、ARM64 プロセッサー、Vulkan 対応の GPU（OpenGL でも動作しますが、パフォーマンスは低下します）、64 ビット版 Android が必要です。Forever には 8 GB 以上の RAM が必要です。** ゲームファイルとサーバーのアカウントは含まれていません。

1. WoW Imito をインストールして開きます。
2. サーバーが指定するクライアントのファイル一式を内部ストレージまたは SD カードにコピーするか、**Game files** から ZIP をダウンロードします。**Forever** はクライアント一覧から選択してください。ログイン、ダウンロード、アップデートは公式 Battle.net が行います。初回のセットアップには数分かかることがあります。
3. 検出されたクライアントを選び、確認画面が表示されたらサーバーアドレスを確認します。フォルダーを手動で選ぶには **Game files**、サーバーを変更するには **Settings > Set realm** を使用します。
4. **PLAY** をタップし、ログインしてキャラクターを選びます。

<br>

<h3 align="center">WoW Imito のセットアップガイド (動画)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=8TMx93QF6KE">
    <img src="https://i.ytimg.com/vi/8TMx93QF6KE/maxresdefault.jpg" alt="WoW Imito のセットアップガイド (動画)" width="720">
  </a>
</p>

<br>

アプリの更新は自動で案内され、利用可能な場合はダウンロード量の少ない差分更新が使われます。自動ダウンロードとインストールを行うには、**Options > Support > Automatically update WoW Imito** を有効にしてください。Android 側で許可や確認が必要になる場合もあります。ランチャー内のアプリ名またはバージョンをタップすると、オフラインのパッチノートを読めます。

<details>
<summary><strong>ハードウェアとストレージ</strong></summary>

従来のクライアントでは、**Snapdragon 640 クラスの性能と 4 GB の RAM** が目安です。グラフィックス機能の対応状況や性能はデバイスによって異なります。

| クライアント | インストール前に確保しておきたい空き容量 |
| --- | --- |
| Vanilla / TBC | 8 GB / 12 GB |
| 標準 WotLK | 22 GB |
| Wrath Rebuffed | 30 GB |
| CoA / Descension コミュニティ版クライアント | 50 GB |

必要な容量はクライアントやアップデートによって変わります。サーバーが指定するクライアントのファイル一式、インターネット接続、ご自身のアカウントを用意してください。

</details>

## 機能と操作

<br>

<h3 align="center">Imito Touch UI の機能 (動画)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=hhpCpuW05fU">
    <img src="https://i.ytimg.com/vi/hhpCpuW05fU/maxresdefault.jpg" alt="Imito Touch UI の機能 (動画)" width="720">
  </a>
</p>

<br>

- **Imito Touch UI：** 移動やサイズ変更が可能な操作ボタンと、固定できるチャットを備えています。**Menu > Touch UI > Show tutorial** で操作方法を学べます。**Save & reload** でレイアウトを保存できます。
- **コントローラーとアドオン：** ConsolePort と任意のアドオンを用意しています。利用できるものはゲームクライアントによって異なります。設定方法は下記を参照してください。
- **2 画面の携帯型ゲーム機：** 独立した第 2 画面に、ミニマップ、チャット、クエスト、プレイヤーとターゲットの情報をリアルタイムで表示します。**Options > Controller > Second-screen controls** を有効にし、再接続には **Displays** を使用します。トラックパッド画面とキーボード画面も利用できます。
- **性能に関する設定：** ECO の上限を **30、40、50、60 FPS** から選択でき、**Low specs** も利用できます。従来のクライアントでは、**Options > Graphics > Graphics driver** から Android Vulkan ドライバー（**.zip / .wcp**）をインポートできます。適用前にアプリがドライバーをチェックします。既定値は引き続き **Automatic** です。
- **言語：** 英語、ドイツ語、チェコ語、ポーランド語、ロシア語、イタリア語、スペイン語、簡体字中国語、日本語、トルコ語、アラビア語に対応しています。**Options > Game > Language** でアプリ、Touch UI、オフラインのパッチノートの言語を変更できます。既定は英語です。翻訳には AI を使用しているため、誤りがあればご報告ください。

> [!TIP]
> CPU/GPU の負荷と温度を抑えるため、**Forever では ECO 30–40 FPS の使用を強くおすすめします**。性能はデバイス、設定、場面によって変わります。

<a name="compatibility"></a>

## 対応クライアントとデバイス

<details>
<summary><strong>対応・テスト済みクライアント</strong></summary>

| クライアント | ゲーム内でのテスト | ゲームのアップデート |
| :--- | :--- | :--- |
| **World of Warcraft - Forever（RAM 8 GB 以上）** | ✅ テスト済み | 公式 Battle.net によるログイン、ダウンロード、アップデート |
| **WoW Vanilla 1.12.1** | ✅ ローカルのテストサーバーで確認済み | サーバーで通常使用する更新方法を利用 |
| **The Burning Crusade 2.4.3** | ✅ ローカルのテストサーバーで確認済み | サーバーで通常使用する更新方法を利用 |
| **Wrath of the Lich King 3.3.5a** | ✅ テスト済み | サーバーで通常使用する更新方法を利用 |
| **Warmane WotLK 3.3.5a** | ✅ テスト済み | サーバーで通常使用する更新方法を利用 |
| **[CoA / Descension コミュニティ版クライアント](https://coa-development.org/)** | ✅ ローカルのテストサーバーで確認済み | WoW Imito 内で直接更新 |
| **[Wrath Rebuffed](https://whitemane.gg/en)** | ✅ テスト済み | WoW Imito 内で直接更新 |
| **[Project Epoch Reborn (3.3.5a)](https://project-epoch.org/)** | ✅ テスト済み | WoW Imito 内で直接更新 |
| **Grimfall (3.3.5a)** | ✅ テスト済み | WoW Imito 内で直接更新 |
| **OctoWoW (Vanilla)** | ✅ ゲーム内で確認済み | WoW Imito 内で直接更新 |
| **Triumvirate (3.3.5a)** | ✅ ゲーム内で確認済み | WoW Imito 内で直接更新 |

サーバーが指定する完全なクライアントを使用してください。CoA の項目はコミュニティ配布版を指しており、公式 Ascension サービスでのテストが確認されたという意味ではありません。

アプリ内更新に対応するゲームでは、**PLAY** または **Settings > Update [client name]** を使用してください。標準の Vanilla、TBC、Wrath では、そのサーバーの更新方法を使用します。Rebuffed の性能を改善したい場合は、**Settings > Text rendering > Original WoW** を試してください。

</details>

<details>
<summary><strong>対応・動作確認済みデバイス</strong></summary>

チェックマークはゲーム内での動作確認が成功したことを示し、FPS を保証するものではありません。ほかのデバイスでも動作する可能性があります。

| デバイス | 動作確認済み |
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

[お使いのデバイスの動作報告](https://github.com/MrAnonymz/WoW-Imito/issues/new?template=device-confirmation.yml)にご協力ください。リストの充実に役立ちます。Pixel 10 Pro XL の動作確認では、プレイヤー独自のグラフィックス設定が使用されています。

</details>

<details>
<summary><strong>FPS の測定結果</strong></summary>

**従来のクライアント — [1.4.1](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.4.1)、HD 1280 × 720、低画質。静止時 / カメラ移動時：**

| クライアント | S21 | S26 |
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

**Forever — [1.5.0](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.5.0)、HD、低画質、レンダースケール 85%、ECO オフ：**

| クライアント | S26 静止時 | S26 カメラ移動時 |
| --- | ---: | ---: |
| World of Warcraft - Forever | 46.0 FPS | 55.9 FPS |

結果はハードウェア、グラフィックス設定、アドオン、場面の複雑さ、温度によって変わります。

</details>

<details>
<summary><strong>アドオンとコントローラーの設定</strong></summary>

任意のアドオンは**既定でオフ**です。キャラクター選択画面の **AddOns** で有効にしてください。利用できるものはクライアントによって異なります。

**Bagnon、ConsolePort、LoseControl、NotPlater、OmniCC、Titan Panel、Immersion、AtlasLoot Enhanced、GearScoreLite、Deadly Boss Mods、SexyMap、X-Perl UnitFrames。**

**MoveAnything** と **MinimapButtonBag** は**既定でオン**です。ゲーム内でアドオンを変更した後は **/reload** を実行してください。

Wrath では **Imito Touch UI** または **ConsolePort** を選び、**WoW Imito Input** は有効のままにしてください。コントローラーを接続しても、この選択は変わりません。オリジナルの Vanilla と TBC では、任意で **ConsolePort Legacy** を利用できます。無効にして再読み込みすると Touch UI に戻れます。

</details>

## プレイ画面

![WoW Imito のプレイ画面](../../assets/screenshots/gameplay-01.png)

![WoW Imito のクエスト会話画面](../../assets/screenshots/gameplay-02.png)

![WoW Imito の所持品画面](../../assets/screenshots/gameplay-03.png)


---

メンテナー：**Mr Anonymz**。非公式のコミュニティプロジェクトであり、Blizzard Entertainment や記載されているサーバーとは提携していません。[サードパーティのクレジットとライセンス](../../THIRD-PARTY-NOTICES.txt) · [ロゴのクレジット](../../assets/clients/CREDITS.txt)。
