<p align="center"><a href="../../README.md">English</a> · <a href="README.de.md">Deutsch</a> · <a href="README.cs.md">Čeština</a> · <a href="README.pl.md">Polski</a> · <a href="README.ru.md">Русский</a> · <a href="README.it.md">Italiano</a> · <a href="README.es.md">Español</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.ja.md">日本語</a> · <a href="README.tr.md">Türkçe</a> · <a href="README.ar.md">العربية</a></p>

<h3 align="center">☕ 支持开发</h3>

<p align="center">如果你喜欢 WoW Imito，可以帮助项目继续开发：<strong><a href="https://buymeacoffee.com/mranonymz">Buy Me a Coffee</a></strong> · <strong><a href="https://buy.stripe.com/fZu7sM8Gm4UA2XGaOIbII01">通过 Stripe 捐赠</a></strong></p>

<table align="center">
  <tbody><tr>
    <td align="center"><img width="180" height="180" alt="捐赠二维码" src="https://github.com/user-attachments/assets/03e67232-7b00-475d-a5e5-cfd65cc6d4d7" /></td>
    <td align="center"><img width="158" height="180" alt="QR" src="https://github.com/user-attachments/assets/5fa4f4ed-4d05-4425-9198-6bd32894773e" /></td>
  </tr></tbody>
</table>

<h3 align="center">感谢支持者</h3>

<p align="center">感谢你支持 WoW Imito！一杯美味的拿铁，能让修复问题的过程多一点愉快、少一点压力。</p>

<table align="center">
  <thead><tr><th>支持者</th></tr></thead>
  <tbody><tr><td><strong>Amunkyinatuxedo9</strong></td></tr></tbody>
</table>










![WoW Imito — 随时随地，畅游你的艾泽拉斯。](../../assets/wow-imito-banner.jpg)

<h1 align="center">WoW Imito</h1>

<h3 align="center">你的艾泽拉斯，你的角色，如今尽在 Android。</h3>

在 Android 手机、平板电脑和掌机上运行原版及定制版 **World of Warcraft** 客户端，包括**通过官方 Battle.net 登录和更新的 WoW Forever**。你可以使用 **Imito Touch UI 或游戏手柄**，并在双屏掌机上使用**实时第二屏 HUD**。Vanilla、TBC、WotLK 及各服务器专用版本，请参阅[支持的客户端](#compatibility)。游玩时无需 PC。






**[下载 APK](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[最新更新说明](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[所有版本](https://github.com/MrAnonymz/WoW-Imito/releases)**

<br>

<!-- community -->
## 源代码与贡献

想修复摇杆问题或改进翻译？请先 Fork 仓库，构建独立的开发版 APK，再提交拉取请求。社区版可在设备上预览诊断信息。许可证限制对项目原创代码的再分发，第三方组件仍适用各自的许可证。

**[源代码](../../community/)** · **[构建指南](../../BUILDING.md)** · **[参与贡献](../../CONTRIBUTING.md)** · **[许可证](../../LICENSE.md)**

<br>

<a name="faq"></a>
<details>
<summary><strong>常见问题 — 下载、登录与安全</strong></summary>

<details>
<summary>为什么 APK 大约有 1 GB？</summary>

WoW Imito 包含在 Android 上运行 WoW 所需的 Windows 兼容软件。安装包的大部分空间用于 Wine、Box64、Linux 运行环境、图形与音频库以及触控界面资源。游戏文件需要另行安装。请为解包后的运行环境和游戏客户端预留额外空间。 APK 还包含 WoW Forever 使用的 Battle.net 启动器文件，占下载体积的相当一部分。

</details>

<details>
<summary>为什么应用会请求访问所有文件？</summary>

WoW Imito 使用 Android 的共享存储空间，在手机或 SD 卡上查找已有的 WoW 文件夹，并读取、导入或更新游戏文件。Android 将此权限称为“所有文件访问权限”，因为它的范围超出你选择的游戏文件夹。

</details>

<details>
<summary>为什么 Android 会询问是否允许从此来源安装应用？</summary>

应用内更新功能通过 Android 的软件包安装程序安装新版 WoW Imito。如果有体积较小的差分更新，应用会重建 APK，并在交给 Android 安装之前校验其 SHA-256。你也可以从 GitHub 下载并手动安装更新。

</details>

<details>
<summary>在哪里输入游戏密码？</summary>

使用经典客户端时，请在所选服务器对应的游戏客户端登录界面登录。使用 WoW Forever 时，请在应用打开的暴雪 Battle.net 启动器中登录。WoW Imito 本身无需单独注册账号。请为每个社区服务器使用不同的密码，并保持 Battle.net 账号保护功能开启。

</details>

<details>
<summary>报告问题时会发送哪些数据？</summary>

提交的报告包含设备型号、应用版本、游戏客户端和故障信息等诊断数据，也包含你添加的说明。报告会经应用的报告转发服务发布为公开的 GitHub Issue。自动崩溃报告默认关闭。请勿在说明中填写密码或个人信息。

</details>

<details>
<summary>为什么杀毒软件或 AI 分析可能会标记这个 APK？</summary>

扫描工具可能会标记范围较广的存储访问权限、更新安装程序、二进制组件或原生钩子。原生钩子用于将游戏的图形、窗口和输入接入 Android。静态分析可以提示值得核查的风险，但无法验证所有运行时行为。仅凭风险标签无法认定 APK 含有恶意代码。 Battle.net 启动器就是一个以二进制形式分发的专有组件。 [第三方组件声明](../../THIRD-PARTY-NOTICES.txt)

</details>

<details>
<summary>如何验证下载的文件？</summary>

从 GitHub 下载 APK，并将其 SHA-256 与同一发行版中的 `SHA256SUMS.txt` 对照。在 Windows 上可运行 `Get-FileHash .\WoW-Imito-Public.apk -Algorithm SHA256`。Android 会检查 APK 签名，并确认更新与已安装应用的签名身份一致。与可信发行版对照可以验证文件的完整性和来源。 [WoW Imito 发行版](https://github.com/MrAnonymz/WoW-Imito/releases)

</details>

</details>

<br>

> [!IMPORTANT]
> **遇到问题了吗？请在 WoW Imito 中打开 Settings > Report problem。** 请说明发生了什么，以及问题出现时你正在进行什么操作。应用会在报告中附上设备和游戏的详细信息，帮助查明原因。
>
> 如需**提出功能建议，或请求支持其他设备或游戏客户端**，请选择 **Other**，并说明希望添加什么。
>
> 如果无法打开 WoW Imito，请[在 GitHub 上创建 issue](https://github.com/MrAnonymz/WoW-Imito/issues/new/choose)，并提供设备型号、Android 版本、应用版本及看到的错误信息。

## 开始游戏

**需要 Android 12 或更高版本、4 GB RAM、ARM64 处理器、支持 Vulkan 的 GPU（也可以使用 OpenGL，但性能较低）和 64 位 Android 系统。Forever 需要至少 8 GB RAM。** 本应用不包含游戏文件或服务器账号。

1. 安装并打开 WoW Imito。
2. 将服务器要求的完整客户端复制到内部存储或 SD 卡，或通过 **Game files** 下载 ZIP 文件。如需游玩 **Forever**，请在客户端列表中选择它；登录、下载和更新由官方 Battle.net 处理。首次设置可能需要几分钟。
3. 选择检测到的客户端，并在出现提示时确认服务器地址。使用 **Game files** 手动选择文件夹，或通过 **Settings > Set realm** 更改服务器。
4. 点击 **PLAY**，登录并选择角色。

<br>

<h3 align="center">WoW Imito 安装与设置指南 (视频)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=8TMx93QF6KE">
    <img src="https://i.ytimg.com/vi/8TMx93QF6KE/maxresdefault.jpg" alt="WoW Imito 安装与设置指南 (视频)" width="720">
  </a>
</p>

<br>

应用会自动提示更新，并在有可用增量更新时下载较小的更新包。启用 **Options > Support > Automatically update WoW Imito** 可自动下载和安装；Android 仍可能要求授予权限或确认。点击启动界面中的应用名称或版本号，即可查看离线更新说明。

<details>
<summary><strong>硬件与存储空间</strong></summary>

对于经典客户端，建议以 **Snapdragon 640 级别的性能和 4 GB RAM** 作为参考起点。图形功能支持情况和性能因设备而异。

| 客户端 | 建议在安装前预留的可用空间 |
| --- | --- |
| Vanilla / TBC | 8 GB / 12 GB |
| 标准 WotLK | 22 GB |
| Wrath Rebuffed | 30 GB |
| CoA / Descension 社区客户端 | 50 GB |

所需存储空间会随客户端和更新而变化。请准备服务器要求的完整客户端、互联网连接及你自己的账号。

</details>

## 功能与操作

<br>

<h3 align="center">Imito Touch UI 功能 (视频)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=hhpCpuW05fU">
    <img src="https://i.ytimg.com/vi/hhpCpuW05fU/maxresdefault.jpg" alt="Imito Touch UI 功能 (视频)" width="720">
  </a>
</p>

<br>

- **Imito Touch UI：** 控件可移动、可调整大小，聊天窗口可固定。打开 **Menu > Touch UI > Show tutorial** 学习操作；使用 **Save & reload** 保存布局。
- **手柄与插件：** 提供 ConsolePort 和可选插件，具体可用内容取决于游戏客户端；设置详情见下文。
- **双屏掌机：** 在独立的第二屏幕上实时显示小地图、聊天、任务及玩家/目标信息。启用 **Options > Controller > Second-screen controls**；使用 **Displays** 重新连接。还可切换到触控板和键盘视图。
- **性能选项：** ECO 提供 **30、40、50 或 60 FPS** 上限，另有 **Low specs** 选项。经典客户端可在 **Options > Graphics > Graphics driver** 中导入 Android Vulkan 驱动（**.zip / .wcp**）。应用会在使用驱动前对其进行检查。默认仍为 **Automatic**。
- **语言：** 英语、德语、捷克语、波兰语、俄语、意大利语、西班牙语、简体中文、日语、土耳其语和阿拉伯语。**Options > Game > Language** 可更改应用、Touch UI 和离线更新说明的语言。默认为英语；翻译使用了 AI 辅助，可能存在错误，欢迎反馈。

> [!TIP]
> **强烈建议在 Forever 中使用 ECO 30–40 FPS**，以降低 CPU/GPU 负载和温度。实际性能取决于设备、设置和场景。

<a name="compatibility"></a>

## 支持的客户端与设备

<details>
<summary><strong>支持并已测试的客户端</strong></summary>

| 客户端 | 游戏内测试 | 游戏更新 |
| :--- | :--- | :--- |
| **World of Warcraft - Forever（8 GB 及以上 RAM）** | ✅ 已测试 | 官方 Battle.net 登录、下载和更新 |
| **WoW Vanilla 1.12.1** | ✅ 已在本地测试服务器上测试 | 使用服务器通常提供的更新方式 |
| **The Burning Crusade 2.4.3** | ✅ 已在本地测试服务器上测试 | 使用服务器通常提供的更新方式 |
| **Wrath of the Lich King 3.3.5a** | ✅ 已测试 | 使用服务器通常提供的更新方式 |
| **Warmane WotLK 3.3.5a** | ✅ 已测试 | 使用服务器通常提供的更新方式 |
| **[CoA / Descension 社区客户端](https://coa-development.org/)** | ✅ 已在本地测试服务器上测试 | 直接在 WoW Imito 中更新 |
| **[Wrath Rebuffed](https://whitemane.gg/en)** | ✅ 已测试 | 直接在 WoW Imito 中更新 |
| **[Project Epoch Reborn (3.3.5a)](https://project-epoch.org/)** | ✅ 已测试 | 直接在 WoW Imito 中更新 |
| **Grimfall (3.3.5a)** | ✅ 已测试 | 直接在 WoW Imito 中更新 |
| **OctoWoW (Vanilla)** | ✅ 已在游戏内测试 | 直接在 WoW Imito 中更新 |
| **Triumvirate (3.3.5a)** | ✅ 已在游戏内测试 | 直接在 WoW Imito 中更新 |

请使用服务器要求的完整客户端。CoA 这一项指的是社区发行版，并不代表已确认测试过官方 Ascension 服务。

对于支持应用内更新的游戏，请使用 **PLAY** 或 **Settings > Update [client name]**。标准 Vanilla、TBC 和 Wrath 请使用服务器提供的更新方式。如需改善 Rebuffed 的性能，可尝试 **Settings > Text rendering > Original WoW**。

</details>

<details>
<summary><strong>支持且已确认可运行的设备</strong></summary>

勾选标记表示已成功在游戏内测试，不保证特定 FPS。其他设备也可能正常运行。

| 设备 | 已确认可运行 |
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

欢迎[提交你的设备运行确认](https://github.com/MrAnonymz/WoW-Imito/issues/new?template=device-confirmation.yml)，帮助扩充此列表。Pixel 10 Pro XL 的运行确认使用了该玩家自定义的图形设置。

</details>

<details>
<summary><strong>FPS 测量结果</strong></summary>

**经典客户端 — [1.4.1](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.4.1)，HD 1280 × 720，低画质。静止 / 移动镜头：**

| 客户端 | S21 | S26 |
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

**Forever — [1.5.0](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.5.0)，HD，低画质，85% 渲染比例，ECO 关闭：**

| 客户端 | S26 静止 | S26 移动镜头 |
| --- | ---: | ---: |
| World of Warcraft - Forever | 46.0 FPS | 55.9 FPS |

结果会因硬件、图形设置、插件、场景复杂度和温度而异。

</details>

<details>
<summary><strong>插件与手柄设置</strong></summary>

可选插件**默认关闭**；可在角色选择界面的 **AddOns** 中启用。可用插件因客户端而异：

**Bagnon、ConsolePort、LoseControl、NotPlater、OmniCC、Titan Panel、Immersion、AtlasLoot Enhanced、GearScoreLite、Deadly Boss Mods、SexyMap 和 X-Perl UnitFrames。**

**MoveAnything** 和 **MinimapButtonBag** **默认开启**。在游戏中更改插件后，请使用 **/reload**。

在 Wrath 中，请选择 **Imito Touch UI** 或 **ConsolePort**，并保持 **WoW Imito Input** 启用。连接手柄不会更改此选择。原版 Vanilla 和 TBC 提供可选的 **ConsolePort Legacy**；将其禁用并重新加载，即可返回 Touch UI。

</details>

## 游戏截图

![WoW Imito 游戏画面](../../assets/screenshots/gameplay-01.png)

![WoW Imito 任务对话](../../assets/screenshots/gameplay-02.png)

![WoW Imito 背包](../../assets/screenshots/gameplay-03.png)


---

由 **Mr Anonymz** 维护。本项目为非官方社区项目，与 Blizzard Entertainment 及上述服务器无隶属关系。[第三方鸣谢与许可证](../../THIRD-PARTY-NOTICES.txt) · [标志素材鸣谢](../../assets/clients/CREDITS.txt)。
