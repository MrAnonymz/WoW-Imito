# Build the WoW Imito community APK

The community APK has a separate package ID, `dev.wowimito`, and a local Android debug signature. It can coexist with the official app. **Use a copy of the game directory** because both apps can modify files in a folder you select.

## 1. Prepare the tools

Use JDK 17, Python 3.9–3.13 and the Android SDK. Install the Android 34 platform, Android SDK Build Tools 30.0.3, NDK 24.0.8215888 and CMake 3.22.1. Set `JAVA_HOME` and `ANDROID_HOME` and put `java`, `javac` and `python` on your PATH. The Gradle 7.3.3 wrapper resolves the Android Gradle plugin 7.2.2 and dependencies on the first run. Use a short local path on Windows.

You can check the source without the Android SDK or an APK. From the repository root, run

```sh
python community/tools/check.py
```

## 2. Import the runtime locally

Save the **full** `WoW-Imito-Public.apk` from [release 1.6.1](https://github.com/MrAnonymz/WoW-Imito/releases/tag/v1.6.1) outside the checkout. A delta or another version will fail the SHA-256 check. The release must be available to you first. Version 1.6.1 replaces two 32-bit Wine libraries used by Forever. Import a fresh runtime for this version and run a clean build after switching from 1.6.0.

From the repository root, run these commands in a Python virtual environment. Replace the example path with your download location. The importer uses zstandard to update the Android data paths in the compressed runtime.

```sh
cd community
python -m pip install -r tools/requirements.txt
python tools/prepare_runtime.py "/path/to/WoW-Imito-Public.apk"
```

On Windows the last argument can be `"C:\Downloads\WoW-Imito-Public.apk"`. The importer checks the entire APK against [runtime.json](community/runtime.json), reads selected assets, mapped Android resources and required ARM64 libraries and writes them to the ignored `app/runtime/` directory. It skips Android app classes, the manifest, signatures and the official report sender. Gradle compiles the community Java and native sources locally.

The [relocation step](community/tools/relocate.py) updates fixed-width data paths for the separate development ID, recalculates the affected module names and reconnects their archive references. The importer refuses to overwrite an existing runtime. Move that directory outside the checkout before changing the pinned release. Keep free space for the imported runtime, build intermediates, Gradle cache and APK.

## 3. Compile

From `community/` on Windows PowerShell, run

```powershell
.\gradlew.bat :app:assembleDebug
```

On macOS or Linux, run

```sh
sh gradlew :app:assembleDebug
```

The result is `community/app/build/outputs/apk/debug/app-debug.apk`. Use an ARM64 Android 12 or newer test device. The launcher appears as **WoW Imito Community**. No production key or report server configuration is required. Official app updates are disabled. The reporting dialog shows a local preview. For classic servers, sign in inside the game. The community project omits server-specific launcher sign-in and its credential storage. Game login, client downloads and other online features still use the network.

## 4. Change and retest

Edit Java, native code or resources and rebuild. After changing Touch UI files, run `python tools/prepare_runtime.py` from `community/` with **no APK argument** to regenerate classic file hashes and the Forever addon. Then build again. Keep generated files out of the pull request.

The source checks cover file boundaries, unsafe import paths, addon packaging and the local diagnostics preview. They do not run the game. Add a short manual test for the affected interaction to your [pull request](CONTRIBUTING.md).
