# Component map

File headers, bundled notices and upstream licenses govern their respective material. A directory can contain work from several authors. The [project license](LICENSE.md) applies only to original, separately owned material.

| Location | Scope and terms |
| --- | --- |
| `community/app/src/main/java`, `cpp` and Android integration | Based on Winlator and WoW Mobile. Preserve [LGPL 2.1](LGPL-2.1.txt) for inherited code and modifications covered by it. Separate upstream libraries retain their own licenses. The copy at `community/LICENSE` is the upstream LGPL text. |
| `community/app/src/main/cpp/libadrenotools` and its bundled dependencies | See the license in each upstream directory, including `lib/linkernsbypass`. |
| `community/app/src/main/vendor` | The ARM64 zstd-jni 1.5.2-3 binding includes a 16 KB alignment rebuild. Keep the accompanying zstd and zstd-jni license and copyright files. |
| `community/app/src/main/assets/wrathrt/addons`, `legacy` and `community/forever` | Original WoW Imito Touch UI code, bindings and layout logic fall under the project license to the extent independently owned. The Arabic implementation derived from LibLocaleOverride-RTL retains Ian Plamondon’s MIT notice in `Localization-LICENSE.txt`. Other upstream terms also prevail. |
| `community/tools`, project guides, translations and tests | The project license covers independently written project material. Preserve original notices for adapted work. |
| Gradle wrapper, dependencies and artwork | The wrapper retains its Gradle notices. Dependencies and third-party assets remain subject to the rights of their respective authors. No license to reuse game art or logos is granted. |
| Locally imported runtime | [Runtime notices](THIRD-PARTY-NOTICES.txt), [addon notices](ADDON-NOTICES.txt), [ConsolePort](ConsolePort-LICENSE.md), `patches/` and individual notices in the APK apply. The import is for local builds. The project does not grant rights to third-party binaries. |

The development tree excludes the official reporting transport, private launcher account integration, signing infrastructure, production credentials and game data. The APK used for local setup is a source of runtime files. It does not supply the Android application classes for the development build.

When adding a dependency, identify its upstream URL, exact version, license, local modifications and matching source or build instructions. If provenance is unclear, raise it during review before merging. See the [LGPL 2.1 terms](https://spdx.org/licenses/LGPL-2.1-only.html) for the applicable source and relinking conditions.
