#!/usr/bin/env python3
"""Stage the pinned upstream Android Shroot bundle, without any companion APK."""
import argparse
import hashlib
from pathlib import Path
import tarfile

VERSION = "1.2.0"
SHA256 = "75678a85fe401648c1b496cd541c62354a3c1634a0f2b879c8370d97ba38c571"
ROOT = f"shroot-{VERSION}-android-aarch64"
HELPERS = ("bootstrap", "image", "run", "service", "supervisor")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    args = parser.parse_args()
    with args.archive.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != SHA256:
            parser.error("The archive does not match the pinned Android bundle.")
    output = Path(__file__).resolve().parent / "build" / "runtime"
    native = output / "jniLibs" / "arm64-v8a"
    notices = output / "assets" / "shroot-notices"
    native.mkdir(parents=True, exist_ok=True)
    notices.mkdir(parents=True, exist_ok=True)
    with tarfile.open(args.archive, "r:gz") as archive:
        files = {"bin/shroot": native / "libshroot_cli.so"}
        for helper in HELPERS:
            name = f"libshroot_guest_{helper}.so"
            files[f"libexec/shroot/{name}"] = native / name
        notices_prefix = f"{ROOT}/share/doc/shroot/"
        for member in archive:
            if member.isfile() and member.name.startswith(notices_prefix):
                relative = Path(member.name.removeprefix(notices_prefix))
                if relative == Path("LICENSE") or relative.parent == Path("licenses"):
                    files[str(Path("share/doc/shroot") / relative)] = notices / relative.name
        files["libexec/shroot/runtime.json"] = notices / "runtime.json"
        for source, target in files.items():
            member = archive.getmember(f"{ROOT}/{source}")
            if not member.isfile():
                parser.error(f"Bundle entry is not a regular file: {source}")
            with archive.extractfile(member) as stream:
                target.write_bytes(stream.read())


if __name__ == "__main__":
    main()
