# WoW Imito Community

[Build a development APK](../BUILDING.md) · [Send a pull request](../CONTRIBUTING.md) · [Component licenses](../COMPONENTS.md)

| To work on | Start here |
| --- | --- |
| Launcher, input, display modes and client selection | [Android code](app/src/main/java/com/winlator/wowmobile/) |
| Windowing, drawing and rendering | [Winlator](app/src/main/java/com/winlator/) and [C/C++](app/src/main/cpp/) |
| WotLK touch controls | [WoWImito](app/src/main/assets/wrathrt/addons/WoWImito/) and [ImitoTouchUI](app/src/main/assets/wrathrt/addons/ImitoTouchUI/) |
| Vanilla and TBC | [Legacy addons](app/src/main/assets/wrathrt/legacy/) |
| WoW Forever | [Android client](app/src/main/java/com/winlator/wowmobile/official/) and [Forever addons](forever/) |
| Translations | [UI catalogs](app/src/main/assets/wrathrt/localization/) and [Android resources](app/src/main/res/) |
| Report fields | [Collector](app/src/main/java/com/winlator/wowmobile/GameReportDiagnostics.java), [filter](app/src/main/java/com/winlator/wowmobile/GameReportDiagnosticsFilter.java) and [local preview](app/src/main/java/com/winlator/wowmobile/CommunityReportPreview.java) |

Use `python tools/check.py` for a quick check with Python and the JDK. See [the build guide](../BUILDING.md) for the offline runtime import and debug APK. All pull requests are reviewed before inclusion in an official build.
