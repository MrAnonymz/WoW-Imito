# WoW Imito 1.6.1

## Touch UI

- Compare gear and quest rewards with your equipped items, choose a slot and equip from the comparison window.
- Open talents with a key binding, preview talents before spending points in CoA, and choose a display-only quest tracker.
- The joystick can recover when the first frames are unreadable. Physical mouse input works again after opening chat.

## WoW Forever

- Reuse an exported installation by selecting the game folder containing `.build.info` and `_forever_`. Battle.net may need to verify the files.
- Overlapping Battle.net dialogs stay visible and respond to taps. The launcher distinguishes an idle installation from a download and offers help if Google sign-in stalls.
- Add-on settings now follow the selected character and respect explicitly disabled add-ons.

## Classic clients and stability

- Automatic discovery finishes sooner. Use a manual scan to search deeper folders. The add-on manager now explains where to put add-ons and how to enable them.
- Fixed Triumvirate downloads and resolution selection on supported Wrath clients. Fixed a DXVK 1.10.3 freeze when the game window changed size before its rendering surface caught up.
- Improved frame handling during heavy input. Problem reports now capture more detail about freezes, memory pressure and unexpected exits. Some device-specific crashes still need confirmation. If you see one, please use **Report a problem** in 1.6.1.

## Box64 cache and a known limitation

Box64 can now reuse translated code after a clean exit, with a 512 MiB cache limit. **Quit from inside the game** to save the cache. Tapping **Stop** can still interrupt the save. We are tracking this in [#537](https://github.com/MrAnonymz/WoW-Imito/issues/537).

## Runtime and updates

- Microsoft Defender flagged two 32-bit Wine libraries in earlier packages. Forever now uses verified WineHQ builds of `srvsvc.dll` and `atlthunk.dll`. Defender found no threats in the complete 1.6.1 release APK or the independently built Community APK.
- In-app updates include direct patches from 1.5.17 through 1.5.22 and 1.6.0. Other installations can use the full signed **WoW-Imito-Public.apk**. The app selects the patch automatically.

## Community contributions

Thank you to [Paulii6661](https://github.com/Paulii6661) for the Touch UI improvements ([#519](https://github.com/MrAnonymz/WoW-Imito/pull/519), [#520](https://github.com/MrAnonymz/WoW-Imito/pull/520)) and to [JDis03](https://github.com/JDis03) for client discovery, Battle.net dialogs and per-character add-on settings ([#524](https://github.com/MrAnonymz/WoW-Imito/pull/524), [#525](https://github.com/MrAnonymz/WoW-Imito/pull/525), [#526](https://github.com/MrAnonymz/WoW-Imito/pull/526)).

To build the Community edition, [import the full 1.6.1 APK and run a clean build](https://github.com/MrAnonymz/WoW-Imito/blob/v1.6.1/BUILDING.md). The editable sources include diagnostic fields, filtering and a local preview. The official report sender and server settings, private sign-in integration and signing credentials stay private to protect player data and the release process.
