# Contributing to WoW Imito

Start with the [component map](COMPONENTS.md) and [contribution terms](LICENSE.md). A small fix can be a translation, a touch gesture, a driver selection rule or a new diagnostic field.

1. Fork [WoW Imito](https://github.com/MrAnonymz/WoW-Imito) and create a topic branch from `main`.
2. Follow the [build guide](BUILDING.md). Use a separate copy of the game folder, especially when testing changes to addons or settings.
3. Reproduce the issue, make a focused change and add a regression check where possible. Run `python community/tools/check.py` from the repository root. Rebuild and try the affected flow.
4. Push your branch to your fork and open a pull request targeting `MrAnonymz/WoW-Imito:main`. Explain the behavior before and after the change, how to reproduce it and which clients, Android versions and GPU profiles you actually tested.
5. The maintainer reviews the patch and merges accepted changes. Only the maintainer signs and distributes official releases.

## Working on diagnostics

In `community/app/src/main/java/com/winlator/wowmobile/`, start with `GameReportDiagnostics.java` for collection and `GameReportDiagnosticsFilter.java` for the fields and allowed values. The community dialog uses `GameReportController.java` and `CommunityReportPreview.java` for a limited on-device preview. It starts with every optional section unchecked.

For a new field, explain why it helps, add a narrow value check, show it only in its selected section and extend `community/tests/CommunityReportPreviewTest.java`. Include tests for missing, invalid and sensitive inputs. The maintainer reviews accepted fields before connecting them to official reports. The preview is a subset of diagnostics.

## Keep the review safe

Use synthetic examples. Leave out personal information, credentials, raw logs, server details, screenshots with account names, game files, imported runtime files, APKs and signing material. Keep the community reporting path local. For a privacy or security issue, contact the maintainer privately before posting technical details.

Keep third-party notices and explain new dependencies. If you have not tested a particular device, say so. A change to a driver rule should include the fallback case as well as the affected GPU.
