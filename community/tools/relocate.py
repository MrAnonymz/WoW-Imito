"""Rebase the fixed-width Android data paths in the pinned community runtime."""
import hashlib
import io
import re
import tarfile

SOURCE_ID = "pub.wowimito"
TARGET_ID = "dev.wowimito"
MODULE = re.compile(r"libwrathrt_rt_([a-f0-9]{64})\.so")
ARCHIVES = (
    "container_pattern.tzst", "rootfs.tzst", "rootfs_patches.tzst",
    "box64/box64-0.4.5-d96343f-imito4.tzst", "graphics_driver/gladio-1.0.tzst",
    "graphics_driver/turnip-26.1.0.tzst", "graphics_driver/virgl-23.1.9.tzst",
    "graphics_driver/vortek-2.1-wrathrt9.tzst",
)


def rebase(data):
    if len(SOURCE_ID) != len(TARGET_ID):
        raise ValueError("The Android IDs must occupy equal space in runtime files")
    for enc in ("ascii", "utf-16le"):
        data = data.replace(SOURCE_ID.encode(enc), TARGET_ID.encode(enc))
    return data


def module(name, data, renamed):
    match = MODULE.fullmatch(name)
    if not match or hashlib.sha256(data).hexdigest() != match.group(1):
        raise ValueError("Invalid native module identity")
    updated = rebase(data)
    if updated != data:
        renamed[name] = "libwrathrt_rt_" + hashlib.sha256(updated).hexdigest() + ".so"
    return renamed.get(name, name), updated


def archives(root, renamed):
    # Only the full runtime import needs this dependency. The source checks run offline.
    import zstandard
    links = set()
    if len(renamed) != 155:
        raise ValueError("Unexpected 1.6.1 runtime layout")
    for path in ARCHIVES:
        src = root / "assets" / path
        dest = src.with_suffix(".rebased")
        # Rewrite the archive stream directly. No TAR paths are extracted to the host.
        with src.open("rb") as source, dest.open("xb") as target, \
                zstandard.ZstdDecompressor().stream_reader(source) as decoded, \
                tarfile.open(fileobj=decoded, mode="r|") as before, \
                zstandard.ZstdCompressor(level=5).stream_writer(target) as encoded, \
                tarfile.open(fileobj=encoded, mode="w|", format=tarfile.GNU_FORMAT) as after:
            for entry in before:
                entry.name = entry.name.replace(SOURCE_ID, TARGET_ID)
                entry.linkname = entry.linkname.replace(SOURCE_ID, TARGET_ID)
                marker, _, name = entry.linkname.partition(":")
                if marker == "wrathrt-native" and name in renamed:
                    entry.linkname = marker + ":" + renamed[name]
                    links.add(name)
                content = None
                if entry.isfile():
                    content = io.BytesIO(rebase(before.extractfile(entry).read()))
                after.addfile(entry, content)
        dest.replace(src)
    if links != set(renamed):
        raise ValueError("Missing or stale native module links")
