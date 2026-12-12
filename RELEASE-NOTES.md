# WoW Imito 1.6.0

## Source Access & Contributions

- You can inspect the community code, build a development APK and submit changes by pull request. The project license explains which parts you may use and share. Community builds preview diagnostics locally.

### What stays private and why

The [community project](https://github.com/MrAnonymz/WoW-Imito/tree/main/community) is designed to build a separate development APK. We intentionally keep three parts private to protect player data and the official release process.

- **Problem reports.** You can edit which diagnostic fields are collected, how they are filtered and what appears in the local preview. The official sender and its server configuration stay private. Community builds do not submit reports.
- **Server-specific sign-in.** We leave out the private launcher integration, its credential storage and the helper that passes sign-in details to the game. For classic servers, sign in inside the game. WoW Forever still uses Battle.net.
- **Release signing.** Only the maintainer holds the official signing key and release credentials. Your build uses a local debug key and a separate app ID, so you can install it alongside the official app.

**You can build and test without requesting private files.** Follow the [build guide](https://github.com/MrAnonymz/WoW-Imito/blob/main/BUILDING.md) to import the runtime locally from the full `WoW-Imito-Public.apk` attached to this release. The importer verifies its SHA-256 first. Game files are supplied separately.

## Gameplay and compatibility

- WoW Forever opens the Battle.net sign-in screen on the affected Pixel 11 Pro XL graphics profile. We verified the form and touch input. Gameplay on this device still needs testing.
- Export and restore Touch UI layouts for characters on the same account. In WotLK you can also use the original WoW interface with touch movement and camera controls.
- The camera responds again after tapping Action Bar 4 in WotLK. The joystick recovers after brief interruptions in game updates.
- WotLK replaces unsupported portrait resolutions at startup. Descension can use CoA64 when installed and falls back to the standard client if the file is missing.
- Updated graphics selection for specific Adreno and Mali profiles. Problem reports now help distinguish launcher delays, graphics errors and early game exits.

The app can download a smaller update from exact public builds of 1.5.17, 1.5.18, 1.5.19, 1.5.20, 1.5.21 and 1.5.22. Other builds receive the full signed APK.
