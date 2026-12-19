"""Run in the GitHub checkout. Requires Python 3.9+ and a JDK, no APK."""
from pathlib import Path
import hashlib
import subprocess
import sys
import tempfile
import zipfile

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import prepare_runtime as runtime

ROOT = runtime.ROOT
JAVA = ROOT / "app/src/main/java"
SOURCE = JAVA / "com/winlator/wowmobile"


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def check_git():
    if not (ROOT.parent / ".git").exists():
        return
    paths = subprocess.check_output(["git", "ls-files", "-z", "--cached", "--others",
                                     "--exclude-standard"], cwd=ROOT.parent)
    for path in paths.decode("utf-8").split("\0"):
        low = "/" + path.lower()
        require(not low.endswith((".apk", ".jks", ".keystore", ".p12", ".pem", ".key",
                                  ".imdelta", ".idsig", ".aab", ".log", "/local.properties",
                                  "/keystore.properties", "/.env")), "Private or generated file: " + path)
        require(not any(folder in low for folder in ("/app/runtime/", "/.gradle/", "/.cxx/",
                                                     "/app/generated-touch/", "/.import-")),
                "Generated path: " + path)


def check_sources():
    for lib, valid in ((runtime.RETIRED_SERVICE, False), (runtime.SERVICE, True),
                       (runtime.RETIRED_ATL, False), (runtime.ATL, True)):
        try:
            path = runtime.destination("lib/arm64-v8a/" + lib, {}, [])
        except ValueError:
            require(not valid, "Rejected the current Wine service DLL")
        else:
            require(valid and path == "jniLibs/arm64-v8a/" + lib, "Unsafe Wine service import")
    relocation = runtime.relocate
    pattern = b"/data/data/pub.wowimito/files/rootfs/lib"
    expected = b"/data/data/dev.wowimito/files/rootfs/lib"
    names = {}
    old = "libwrathrt_rt_" + hashlib.sha256(pattern).hexdigest() + ".so"
    name, updated = relocation.module(old, pattern, names)
    require(len(pattern) == len(updated) and updated == expected and names[old] == name
            and name == "libwrathrt_rt_" + hashlib.sha256(expected).hexdigest() + ".so",
            "Broken runtime relocation")
    try:
        relocation.module(old, pattern + b"x", names)
    except ValueError:
        pass
    else:
        raise SystemExit("Accepted a corrupt module")
    gradle = (ROOT / "app/build.gradle").read_text("utf-8")
    require("applicationId 'dev.wowimito'" in gradle and
            "signingConfigs" not in gradle and "variant.ignore = true" in gradle,
            "Review development identity and signing")
    for name in ("CommunityReportPreview", "GameReportController", "GameReportDelivery",
                 "GameCrashReport", "GameJavaReport"):
        text = (SOURCE / (name + ".java")).read_text("utf-8")
        for marker in ("java.net.", "openConnection(", "okhttp", "https://", "http://",
                       "ACTION_SEND", "ClipboardManager", "FileOutputStream"):
            require(marker not in text, "Unexpected delivery path in " + name)
    for name in ("WrathRTAuthClient", "WrathRTAutoLogin", "WrathRTHandoffServer",
                 "WrathRTCredentialVault", "WrathRTAccountDialog", "GameReportDialogs", "GameNativeReport", "GameReportNativeFilter"):
        require(not (SOURCE / (name + ".java")).exists(), "Unexpected private integration")
    for bad in ("/x", "../x", "assets/../file", "C:/file", "a\\b", "a//b", "a/./b"):
        try:
            runtime.safe(bad)
        except ValueError:
            continue
        raise SystemExit("Unsafe import path accepted")
    for bad in ("assets/wrathrt/WrathRTMobileStart.exe", "classes.dex", "META-INF/key", "AndroidManifest.xml", "lib/arm64-v8a/libwinlator.so"):
        require(runtime.destination(bad, {}, []) is None, "Unexpected runtime import")
    runtime.refresh()
    with zipfile.ZipFile(ROOT / "app/generated-touch/wrathrt/forever/touch.zip") as addon:
        require(addon.testzip() is None and "WoWImito/Core.lua" in addon.namelist(),
                "Invalid Forever addon")


def check_preview():
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8",
                        "-sourcepath", str(JAVA), "-d", classes,
                        str(SOURCE / "CommunityReportPreview.java"),
                        str(ROOT / "tests/CommunityReportPreviewTest.java")], check=True)
        subprocess.run(["java", "-cp", classes, "com.winlator.wowmobile.CommunityReportPreviewTest"],
                       check=True)


def check_discovery():
    tests = ("ClientDiscoveryTest", "ForeverDiscoveryTest")
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run(["javac", "-encoding", "UTF-8", "-sourcepath", str(JAVA), "-d", classes,
                        *(str(ROOT / "tests" / (name + ".java")) for name in tests)], check=True)
        for name in tests:
            subprocess.run(["java", "-cp", classes, "com.winlator.wowmobile." + name, classes], check=True)


if __name__ == "__main__":
    check_git()
    check_sources()
    check_preview()
    check_discovery()
    print("PASS: file checks, import boundaries, addon packaging and diagnostic preview.")
