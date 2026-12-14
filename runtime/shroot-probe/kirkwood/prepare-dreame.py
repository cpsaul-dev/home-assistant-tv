#!/usr/bin/env python3
"""Build the offline integration runtime asset from verified inputs."""
import argparse
import hashlib
from pathlib import Path, PurePosixPath
import shutil
import tarfile
import tempfile
import zipfile

WHEEL = "mini_racer-0.14.1-py3-none-musllinux_1_2_aarch64.whl"
WHEEL_SHA256 = "6788f31608c6c5d0faac4e6b4f36fc5498885f951e510717e8825eaebae6a4c5"
ALPINE_PACKAGES = {
    "gcompat-1.1.0-r4.apk": (
        "bf29d0a19fc14adf6981d406a5c7fb37ad56b6c307df27be4afde56b712fd51d",
        ("lib/ld-linux-aarch64.so.1", "lib/libgcompat.so.0"),
    ),
    "libucontext-1.3.3-r0.apk": (
        "910a400f928871b0d4a6b50dfd3f43a238278439930794418d27afa8827a43bb",
        ("usr/lib/libucontext.so.1",),
    ),
    "musl-obstack-1.2.3-r2.apk": (
        "2ca6d73b8a9cac1744224bf55d1a6aa5d7cbe828ba08d8b0a5d8ad507f4e8daa",
        ("usr/lib/libobstack.so.1.0.0",),
    ),
}
ALPINE_SOURCES = {
    "gcompat-1.1.0.tar.gz":
        "8f27aa8d268586ecb647bc147a9d56704d087b0f3ac357c6c239958663ec9e9e428e6cfdb9a063ead5c2098444cc4a7c4567c18477309feb05ed3de01b24f9e8",
    "libucontext-1.3.3.tar.xz":
        "dbfe17bcd4efacf3cc688fbf96862a104b50fd66ab793644b1608f1abd65e56fab9cb005396e758cb4b9a3838981c6e68a6e04866d016dbb89e987d8e241e0c5",
    "musl-obstack-1.2.3.tar.gz":
        "b2bbed19c4ab2714ca794bdcb1a84fad1af964e884d4f3bbe91c9937ca089d92b8472cb05ebe998a9f5c85cb922b9b458db91eff29077bd099942e1ce18e16cc",
}


def verified(path, algorithm, expected):
    with path.open("rb") as source:
        actual = hashlib.file_digest(source, algorithm).hexdigest()
    if actual != expected:
        raise ValueError(f"Checksum mismatch: {path.name}")
    return path


def install_wheel(wheel, site):
    with zipfile.ZipFile(wheel) as archive:
        for item in archive.infolist():
            path = PurePosixPath(item.filename)
            if item.is_dir():
                continue
            if path.is_absolute() or ".." in path.parts:
                raise ValueError("Invalid wheel member")
            if path.parts[:2] == ("mini_racer-0.14.1.data", "purelib"):
                path = PurePosixPath(*path.parts[2:])
            if path.parts[0] not in {"py_mini_racer", "mini_racer-0.14.1.dist-info"}:
                raise ValueError(f"Unexpected wheel member: {path}")
            target = site / path
            target.parent.mkdir(parents=True, exist_ok=True)
            with archive.open(item) as source, target.open("wb") as output:
                shutil.copyfileobj(source, output)


def build(inputs, output, wheels=None):
    wheel = verified(inputs / WHEEL, "sha256", WHEEL_SHA256)
    with tempfile.TemporaryDirectory() as work:
        root = Path(work)
        libs = root / "lib"
        libs.mkdir()
        install_wheel(wheel, root / "site")
        for filename, (digest, libraries) in ALPINE_PACKAGES.items():
            with tarfile.open(verified(inputs / filename, "sha256", digest),
                              ignore_zeros=True) as archive:
                for library in libraries:
                    with archive.extractfile(library) as source, (libs / Path(library).name).open("wb") as target:
                        shutil.copyfileobj(source, target)
        for soname in ("libc.so.6", "libpthread.so.0", "libm.so.6"):
            (libs / soname).symlink_to("libgcompat.so.0")
        (libs / "libobstack.so.1").symlink_to("libobstack.so.1.0.0")
        sources = root / "sources"
        sources.mkdir()
        for filename, digest in ALPINE_SOURCES.items():
            shutil.copyfile(verified(inputs / filename, "sha512", digest), sources / filename)
        shutil.copyfile(Path(__file__).with_name("dreame-bootstrap.py"), root / "activate.py")
        if wheels is not None:
            wheelhouse = root / "wheels"
            wheelhouse.mkdir()
            checksums = Path(__file__).with_name("community-wheels.sha256")
            for line in checksums.read_text().splitlines():
                digest, filename = line.split()
                shutil.copyfile(verified(wheels / filename, "sha256", digest), wheelhouse / filename)
        with tarfile.open(output, "w:gz") as archive:
            for entry in sorted(root.iterdir()):
                archive.add(entry, arcname=entry.name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--wheels", type=Path)
    args = parser.parse_args()
    build(args.inputs, args.output, args.wheels)
