"""Import the pinned runtime once, then rebuild the editable addon packages."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import sys
import tempfile
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import relocate

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app"
RUNTIME = APP / "runtime"
SOURCE = APP / "src/main/assets"
ADDONS = ("addons/WoWImito", "addons/ImitoTouchUI",
          "legacy/tbc/ImitoLegacy", "legacy/vanilla/ImitoLegacy")
FOREVER = ("touch.zip", "touch.sha256", "touch-load-files.txt")


def digest(source):
    h = hashlib.sha256()
    for block in iter(lambda: source.read(1024 * 1024), b""):
        h.update(block)
    return h.hexdigest()


def safe(name):
    parts = PurePosixPath(name).parts
    if (not parts or any(part in (".", "..") or part.endswith((" ", ".")) for part in parts)
            or name.startswith("/") or "\\" in name or ":" in name or "/".join(parts) != name):
        raise ValueError("Unexpected archive path")
    return name


RETIRED_ATL = "libwrathrt_rt_4d1c21f140834f78b46961af547254c2142a2e1c834230067fc3e3cf9c573285.so"
ATL = "libwrathrt_rt_6115886d7cd1d14abdd0d5adc32140e77e616ead195e6d8f325cb668015cd00d.so"
RETIRED_SERVICE = "libwrathrt_rt_185da3205b203dfb0ac4797a52354356c671aa0aea8f5e375d3e55679a8eebc4.so"
SERVICE = "libwrathrt_rt_53bfc682dcdaa5d4e100366ca9485d3da28612156b9e64617b552961ceeef3a9.so"


def destination(name, resources, libs):
    if name in resources:
        return "res/" + safe(resources[name])
    if name.startswith("lib/arm64-v8a/"):
        lib = name.split("/")[-1]
        if lib in (RETIRED_SERVICE, RETIRED_ATL):
            raise ValueError("This APK contains a retired Wine DLL")
        if lib in libs or re.fullmatch(r"libwrathrt_rt_[0-9a-f]{64}\.so", lib):
            return "jniLibs/arm64-v8a/" + lib
    if not name.startswith("assets/"):
        return None
    rel = name[len("assets/"):]
    if (rel == "wrathrt/WrathRTMobileStart.exe"
            or rel.startswith(("release-notes/", "dexopt/"))
            or any(rel.startswith("wrathrt/" + folder + "/") for folder in ADDONS)
            or rel in {"wrathrt/forever/" + s for s in FOREVER}
            or (rel.startswith("wrathrt/localization/") and rel.endswith((".lua", ".json")))):
        return None
    if name.lower().endswith((".dex", ".apk", ".jks", ".keystore")):
        raise ValueError("Unexpected file in assets")
    return name


def import_runtime(apk):
    lock = json.loads((ROOT / "runtime.json").read_text("utf-8"))
    if RUNTIME.exists():
        raise SystemExit("app/runtime already exists. Move it out before importing again.")
    with apk.open("rb") as source:
        if digest(source) != lock["sha256"]:
            raise SystemExit("Expected the exact full WoW Imito 1.6.1 APK. SHA-256 mismatch.")
        with tempfile.TemporaryDirectory(dir=APP, prefix=".import-") as work, zipfile.ZipFile(source) as z:
            folder = Path(work) / "runtime"
            used = set()
            renamed = {}
            for item in z.infolist():
                if item.is_dir():
                    continue
                out = destination(safe(item.filename), lock["resources"], lock["libraries"])
                if out is None:
                    continue
                native = None
                if out.startswith("jniLibs/arm64-v8a/libwrathrt_rt_"):
                    name, native = relocate.module(out.split("/")[-1], z.read(item), renamed)
                    out = "jniLibs/arm64-v8a/" + name
                if stat.S_ISLNK(item.external_attr >> 16) or out.lower() in used:
                    raise ValueError("Unexpected duplicate or link")
                used.add(out.lower())
                target = folder / safe(out)
                target.parent.mkdir(parents=True, exist_ok=True)
                if native is None:
                    with z.open(item) as src, target.open("xb") as dst:
                        shutil.copyfileobj(src, dst, 1024 * 1024)
                else:
                    with target.open("xb") as dst:
                        dst.write(native)
            if len(used) != lock["runtimeFiles"]:
                raise ValueError("Incomplete import")
            if any("jnilibs/arm64-v8a/" + lib not in used for lib in (SERVICE, ATL)):
                raise ValueError("Missing updated Wine DLL")
            relocate.archives(folder, renamed)
            identity = lock["sha256"] + ":" + relocate.TARGET_ID + ":1"
            (folder / "identity").write_text(identity, encoding="ascii")
            folder.rename(RUNTIME)
    print("Runtime verified and imported.")


def entries(folder):
    for path in sorted(folder.rglob("*")):
        if path.is_symlink() or not path.resolve().is_relative_to(folder.resolve()):
            raise ValueError("Addon sources must be regular files")
        if path.is_file() and path.name != "files.sha256":
            name = safe(path.relative_to(folder).as_posix())
            if not re.fullmatch(r"[a-zA-Z0-9_ .'/\-]+", name):
                raise ValueError("Unsupported addon filename")
            yield name, path


def refresh():
    # Keep generated indexes separate from source files and imported binaries.
    target = APP / "generated-touch/wrathrt"
    for addon in ADDONS:
        lines = []
        for name, file in entries(SOURCE / "wrathrt" / addon):
            with file.open("rb") as stream:
                lines.append(digest(stream) + "  " + name + "\n")
        if not 1 <= len(lines) <= 256:
            raise ValueError("Empty or oversized addon")
        dest = target / addon / "files.sha256"
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes("".join(lines).encode("ascii"))

    dest = target / "forever"
    dest.mkdir(parents=True, exist_ok=True)
    records = []
    with zipfile.ZipFile(dest / "touch.zip", "w") as archive:
        for name, file in entries(ROOT / "forever"):
            if not name.startswith(("WoWImito/", "ImitoTouchUI/")):
                raise ValueError("Unknown Forever addon")
            data = file.read_bytes()
            archive.writestr(zipfile.ZipInfo(name), data, zipfile.ZIP_DEFLATED)
            if name.endswith((".lua", ".xml", ".toc")):
                records.append(f"{len(data)} {name}\n")
    if not records:
        raise ValueError("Missing Forever sources")
    with (dest / "touch.zip").open("rb") as stream:
        (dest / "touch.sha256").write_bytes((digest(stream) + "\n").encode("ascii"))
    (dest / "touch-load-files.txt").write_bytes("".join(records).encode("ascii"))
    print("Rebuilt classic indexes and Forever addon.")


if __name__ == "__main__":
    if len(sys.argv) > 2:
        raise SystemExit("Usage: python tools/prepare_runtime.py [full-1.6.1.apk]")
    if len(sys.argv) == 2:
        import_runtime(Path(sys.argv[1]))
    refresh()
