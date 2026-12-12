<p align="center"><a href="../../README.md">English</a> · <a href="README.de.md">Deutsch</a> · <a href="README.cs.md">Čeština</a> · <a href="README.pl.md">Polski</a> · <a href="README.ru.md">Русский</a> · <a href="README.it.md">Italiano</a> · <a href="README.es.md">Español</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.ja.md">日本語</a> · <a href="README.tr.md">Türkçe</a> · <a href="README.ar.md">العربية</a></p>

<h3 align="center">☕ Apoya el desarrollo</h3>

<p align="center">Si disfrutas de WoW Imito, puedes ayudar a que el desarrollo continúe: <strong><a href="https://buymeacoffee.com/mranonymz">Buy Me a Coffee</a></strong> · <strong><a href="https://buy.stripe.com/fZu7sM8Gm4UA2XGaOIbII01">Donar con Stripe</a></strong></p>

<table align="center">
  <tbody><tr>
    <td align="center"><img width="180" height="180" alt="Código QR para donar" src="https://github.com/user-attachments/assets/03e67232-7b00-475d-a5e5-cfd65cc6d4d7" /></td>
    <td align="center"><img width="158" height="180" alt="QR" src="https://github.com/user-attachments/assets/5fa4f4ed-4d05-4425-9198-6bd32894773e" /></td>
  </tr></tbody>
</table>

<h3 align="center">Gracias por vuestro apoyo</h3>

<p align="center">¡Gracias por apoyar WoW Imito! Un buen latte hace que corregir errores sea un poco más agradable y un poco menos estresante.</p>

<table align="center">
  <thead><tr><th>Colaborador</th></tr></thead>
  <tbody><tr><td><strong>Amunkyinatuxedo9</strong></td></tr></tbody>
</table>










![WoW Imito — Tu Azeroth. Donde quieras.](../../assets/wow-imito-banner.jpg)

<h1 align="center">WoW Imito</h1>

<h3 align="center">Tu Azeroth. Tu personaje. Ahora en Android.</h3>

Ejecuta clientes originales y modificados de **World of Warcraft** en móviles, tabletas y consolas portátiles Android, incluido **WoW Forever con inicio de sesión y actualizaciones a través del Battle.net oficial**. Usa **Imito Touch UI o un mando**, con un **HUD en vivo en la segunda pantalla** de las consolas portátiles con dos pantallas. Consulta los [clientes admitidos](#compatibility) para Vanilla, TBC, WotLK y las versiones específicas de cada servidor. No necesitas un PC mientras juegas.






**[Descargar APK](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Últimas notas de versión](https://github.com/MrAnonymz/WoW-Imito/releases/latest)** · **[Todas las versiones](https://github.com/MrAnonymz/WoW-Imito/releases)**

<br>

<!-- community -->
## Código fuente y contribuciones

¿Quieres corregir el joystick o mejorar una traducción? Crea un fork, compila un APK de desarrollo independiente y envía una pull request. La versión de la comunidad muestra una vista previa del diagnóstico en tu dispositivo. La licencia limita la redistribución del código original del proyecto. Se mantienen las licencias de terceros.

**[Código](../../community/)** · **[Compilación](../../BUILDING.md)** · **[Contribuir](../../CONTRIBUTING.md)** · **[Licencia](../../LICENSE.md)**

<br>

<a name="faq"></a>
<details>
<summary><strong>FAQ — Descarga, inicio de sesión y seguridad</strong></summary>

<details>
<summary>¿Por qué ocupa el APK alrededor de 1 GB?</summary>

WoW Imito incluye el software de compatibilidad con Windows necesario para ejecutar WoW en Android. Wine, Box64, el entorno Linux, las bibliotecas de gráficos y sonido y los archivos de la interfaz táctil ocupan la mayor parte del paquete. Los archivos del juego se instalan por separado. Reserva espacio adicional para el entorno descomprimido y tu cliente de juego. El APK también incluye los archivos del lanzador Battle.net para WoW Forever, que ocupan una parte considerable de la descarga.

</details>

<details>
<summary>¿Por qué pide la aplicación acceso a todos los archivos?</summary>

WoW Imito usa el almacenamiento compartido de Android para encontrar carpetas de WoW en el dispositivo o en la tarjeta SD y para leer, importar o actualizar archivos del juego. Android llama a este permiso «Acceso a todos los archivos» porque va más allá de la carpeta de juego elegida.

</details>

<details>
<summary>¿Por qué pregunta Android si permito instalar desde esta fuente?</summary>

El actualizador de la aplicación usa el instalador de paquetes de Android para instalar nuevas versiones de WoW Imito. Si hay una actualización diferencial más pequeña, la aplicación reconstruye el APK y comprueba su SHA-256 antes de entregarlo a Android. También puedes instalar manualmente las actualizaciones desde GitHub.

</details>

<details>
<summary>¿Dónde introduzco mi contraseña del juego?</summary>

En los clientes clásicos, inicia sesión en la pantalla de acceso del cliente del reino que hayas elegido. Para WoW Forever, la aplicación abre el lanzador Battle.net de Blizzard para que inicies sesión. WoW Imito no requiere una cuenta propia. Usa una contraseña distinta para cada reino de la comunidad y mantén activada la protección de tu cuenta de Battle.net.

</details>

<details>
<summary>¿Qué datos se envían cuando informo de un problema?</summary>

El informe incluye información de diagnóstico, como el modelo del dispositivo, la versión de la aplicación, el cliente del juego y datos del fallo, además de la nota que añadas. El servicio de informes de la aplicación lo publica como una incidencia pública en GitHub. Los informes automáticos de cierres inesperados están desactivados de forma predeterminada. No incluyas contraseñas ni datos personales en la nota.

</details>

<details>
<summary>¿Por qué un antivirus o un análisis con IA podría marcar el APK?</summary>

Un escáner puede señalar el acceso amplio al almacenamiento, el instalador de actualizaciones, los componentes binarios o los hooks nativos. Estos hooks ayudan a conectar los gráficos, las ventanas y los controles del juego con Android. Un análisis estático puede detectar riesgos que conviene investigar. No puede verificar todo el comportamiento en ejecución y una etiqueta de riesgo por sí sola no demuestra que el APK sea malicioso. El lanzador Battle.net es un ejemplo de componente propietario distribuido en formato binario. [Avisos de componentes de terceros](../../THIRD-PARTY-NOTICES.txt)

</details>

<details>
<summary>¿Cómo compruebo la descarga?</summary>

Descarga el APK de GitHub y compara su SHA-256 con `SHA256SUMS.txt` de la misma versión. En Windows, usa `Get-FileHash .\WoW-Imito-Public.apk -Algorithm SHA256`. Android comprueba la firma del APK y verifica que las actualizaciones correspondan a la identidad de firma de la aplicación instalada. La comparación con una versión de confianza permite verificar la integridad y el origen del archivo. [Versiones de WoW Imito](https://github.com/MrAnonymz/WoW-Imito/releases)

</details>

</details>

<br>

> [!IMPORTANT]
> **¿Has encontrado un error? Abre Settings > Report problem en WoW Imito.** Describe qué ha ocurrido y qué estabas haciendo cuando apareció el problema. La aplicación incluye información del dispositivo y del juego en el informe para ayudar a investigar la causa.
>
> Para **solicitar funciones o soporte para otro dispositivo o cliente del juego**, elige **Other** y explica qué te gustaría que se añadiera.
>
> Si WoW Imito no se abre, [crea una incidencia en GitHub](https://github.com/MrAnonymz/WoW-Imito/issues/new/choose) e incluye el modelo del dispositivo, la versión de Android, la versión de la aplicación y el error que aparece.

## Empieza a jugar

**Se necesita Android 12 o posterior, 4 GB de RAM, un procesador ARM64, una GPU con Vulkan (también funciona con OpenGL, pero con menor rendimiento) y Android de 64 bits. Forever requiere al menos 8 GB de RAM.** No se incluyen archivos del juego ni cuentas de servidor.

1. Instala WoW Imito y abre la aplicación.
2. Copia el cliente completo que requiera tu servidor al almacenamiento interno o a una tarjeta SD, o descarga un ZIP mediante **Game files**. Para **Forever**, selecciónalo en la lista de clientes; el Battle.net oficial gestiona el inicio de sesión, las descargas y las actualizaciones. La configuración inicial puede tardar unos minutos.
3. Selecciona el cliente detectado y confirma la dirección del servidor cuando se solicite. Usa **Game files** para seleccionar una carpeta manualmente o **Settings > Set realm** para cambiar de servidor.
4. Pulsa **PLAY**, inicia sesión y elige tu personaje.

<br>

<h3 align="center">Guía de configuración de WoW Imito (vídeo)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=8TMx93QF6KE">
    <img src="https://i.ytimg.com/vi/8TMx93QF6KE/maxresdefault.jpg" alt="Guía de configuración de WoW Imito (vídeo)" width="720">
  </a>
</p>

<br>

Las actualizaciones de la aplicación se ofrecen automáticamente y usan descargas delta más pequeñas cuando están disponibles. Activa **Options > Support > Automatically update WoW Imito** para descargar e instalar automáticamente; Android puede seguir solicitando permiso o confirmación. Toca el nombre o la versión de la aplicación en el lanzador para consultar las notas de versión sin conexión.

<details>
<summary><strong>Hardware y almacenamiento</strong></summary>

Para los clientes clásicos, se recomienda como punto de partida un **rendimiento similar al Snapdragon 640 y 4 GB de RAM**. El soporte gráfico y el rendimiento dependen del dispositivo.

| Cliente | Espacio libre recomendado antes de instalar |
| --- | --- |
| Vanilla / TBC | 8 GB / 12 GB |
| WotLK estándar | 22 GB |
| Wrath Rebuffed | 30 GB |
| Cliente comunitario CoA / Descension | 50 GB |

El espacio necesario varía según el cliente y las actualizaciones. Usa el cliente completo que requiera tu servidor, una conexión a internet y tu propia cuenta.

</details>

## Funciones y controles

<br>

<h3 align="center">Funciones de Imito Touch UI (vídeo)</h3>

<p align="center">
  <a href="https://www.youtube.com/watch?v=hhpCpuW05fU">
    <img src="https://i.ytimg.com/vi/hhpCpuW05fU/maxresdefault.jpg" alt="Funciones de Imito Touch UI (vídeo)" width="720">
  </a>
</p>

<br>

- **Imito Touch UI:** controles que puedes mover y redimensionar, y chat que puedes fijar. Abre **Menu > Touch UI > Show tutorial** para aprender a usar los controles; **Save & reload** guarda tu distribución.
- **Mandos y addons:** ConsolePort y addons opcionales cuya disponibilidad depende del cliente del juego; más abajo encontrarás los detalles de configuración.
- **Consolas portátiles con dos pantallas:** minimapa, chat, misiones e información del jugador y del objetivo en vivo en una pantalla independiente. Activa **Options > Controller > Second-screen controls**; usa **Displays** para volver a conectar. También hay vistas de panel táctil y teclado.
- **Opciones de rendimiento:** límites ECO de **30, 40, 50 o 60 FPS**, **Low specs** e importación de controladores Vulkan para Android (**.zip / .wcp**) en **Options > Graphics > Graphics driver** para los clientes clásicos. La aplicación comprueba el controlador antes de aplicarlo. **Automatic** sigue siendo la opción predeterminada.
- **Idiomas:** inglés, alemán, checo, polaco, ruso, italiano, español, chino simplificado, japonés, turco y árabe. **Options > Game > Language** cambia el idioma de la aplicación, Touch UI y las notas de versión sin conexión. El inglés es el idioma predeterminado; las traducciones asistidas por IA pueden contener errores. Si encuentras alguno, comunícalo.

> [!TIP]
> **Se recomienda encarecidamente ECO a 30–40 FPS en Forever** para reducir la carga de CPU/GPU y las temperaturas. El rendimiento depende del dispositivo, los ajustes y la escena.

<a name="compatibility"></a>

## Clientes y dispositivos admitidos

<details>
<summary><strong>Clientes admitidos y probados</strong></summary>

| Cliente | Pruebas dentro del juego | Actualizaciones del juego |
| :--- | :--- | :--- |
| **World of Warcraft - Forever (8 GB+ RAM)** | ✅ Probado | Inicio de sesión, descargas y actualizaciones mediante Battle.net oficial |
| **WoW Vanilla 1.12.1** | ✅ Probado en un reino local de pruebas | Usa el método de actualización habitual de tu servidor |
| **The Burning Crusade 2.4.3** | ✅ Probado en un reino local de pruebas | Usa el método de actualización habitual de tu servidor |
| **Wrath of the Lich King 3.3.5a** | ✅ Probado | Usa el método de actualización habitual de tu servidor |
| **Warmane WotLK 3.3.5a** | ✅ Probado | Usa el método de actualización habitual de tu servidor |
| **[Cliente comunitario CoA / Descension](https://coa-development.org/)** | ✅ Probado en un reino local de pruebas | Actualizaciones directas en WoW Imito |
| **[Wrath Rebuffed](https://whitemane.gg/en)** | ✅ Probado | Actualizaciones directas en WoW Imito |
| **[Project Epoch Reborn (3.3.5a)](https://project-epoch.org/)** | ✅ Probado | Actualizaciones directas en WoW Imito |
| **Grimfall (3.3.5a)** | ✅ Probado | Actualizaciones directas en WoW Imito |
| **OctoWoW (Vanilla)** | ✅ Probado dentro del juego | Actualizaciones directas en WoW Imito |
| **Triumvirate (3.3.5a)** | ✅ Probado dentro del juego | Actualizaciones directas en WoW Imito |

Usa el cliente completo de tu servidor. La entrada de CoA se refiere a la distribución de la comunidad, no a una prueba confirmada del servicio oficial de Ascension.

Para los juegos con actualización integrada, usa **PLAY** o **Settings > Update [client name]**, donde aparece el nombre del cliente. Vanilla, TBC y Wrath estándar usan el método de actualización de tu servidor. Para mejorar el rendimiento de Rebuffed, prueba **Settings > Text rendering > Original WoW**.

</details>

<details>
<summary><strong>Dispositivos con funcionamiento confirmado</strong></summary>

Las marcas indican que se ha probado el juego con éxito; no garantizan una cantidad de FPS. Otros dispositivos también pueden funcionar.

| Dispositivo | Funcionamiento confirmado |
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

[Confirma tu dispositivo](https://github.com/MrAnonymz/WoW-Imito/issues/new?template=device-confirmation.yml) para ayudar a ampliar esta lista. La confirmación del Pixel 10 Pro XL se realizó con los ajustes gráficos personalizados del jugador.

</details>

<details>
<summary><strong>Mediciones de FPS</strong></summary>

**Clientes clásicos — [1.4.1](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.4.1), HD 1280 × 720, gráficos bajos. En reposo / al mover la cámara:**

| Cliente | S21 | S26 |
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

**Forever — [1.5.0](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.5.0), HD, gráficos bajos, escala de renderizado del 85%, ECO desactivado:**

| Cliente | S26 en reposo | S26 al mover la cámara |
| --- | ---: | ---: |
| World of Warcraft - Forever | 46.0 FPS | 55.9 FPS |

Los resultados varían según el hardware, los ajustes gráficos, los addons, la complejidad de la escena y la temperatura.

</details>

<details>
<summary><strong>Configuración de addons y mandos</strong></summary>

Los addons opcionales están **DESACTIVADOS de forma predeterminada**; actívalos en **AddOns** en la selección de personajes. Su disponibilidad depende del cliente:

**Bagnon, ConsolePort, LoseControl, NotPlater, OmniCC, Titan Panel, Immersion, AtlasLoot Enhanced, GearScoreLite, Deadly Boss Mods, SexyMap y X-Perl UnitFrames.**

**MoveAnything** y **MinimapButtonBag** están **ACTIVADOS de forma predeterminada**. Usa **/reload** después de cambiar addons dentro del juego.

En Wrath, elige **Imito Touch UI** o **ConsolePort** y mantén activado **WoW Imito Input**. Conectar un mando no cambia esta elección. Vanilla y TBC originales ofrecen **ConsolePort Legacy** como opción; desactívalo y recarga para volver a Touch UI.

</details>

## Capturas del juego

![Partida de WoW Imito](../../assets/screenshots/gameplay-01.png)

![Diálogo de misión en WoW Imito](../../assets/screenshots/gameplay-02.png)

![Inventario de WoW Imito](../../assets/screenshots/gameplay-03.png)


---

Mantenido por **Mr Anonymz**. Proyecto comunitario no oficial, sin afiliación con Blizzard Entertainment ni con los servidores indicados. [Créditos y licencias de terceros](../../THIRD-PARTY-NOTICES.txt) · [Créditos de los logotipos](../../assets/clients/CREDITS.txt).
