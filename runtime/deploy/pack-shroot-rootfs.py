#!/usr/bin/env python3
"""Repack a verified, flattened image as a GNU tar rootfs for Shroot."""

import argparse
import gzip
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import sys
import tarfile
import tempfile


PORTABLE_FIELDS = {"path", "linkpath", "mtime", "size", "uid", "gid", "uname", "gname"}


def verify_path(name):
    path = PurePosixPath(name)
    if path.is_absolute() or ".." in path.parts:
        raise ValueError("A rootfs entry escapes the archive")


def pack(source, destination):
    if destination.exists() or destination.is_symlink():
        raise FileExistsError("Choose a new output file")
    descriptor, temporary = tempfile.mkstemp(prefix=".rootfs-", dir=destination.parent)
    staging = Path(temporary)
    try:
        with os.fdopen(descriptor, "wb") as target, gzip.GzipFile(
            filename="", fileobj=target, mode="wb", compresslevel=2, mtime=0
        ) as compressed, tarfile.open(
            fileobj=source, mode="r|*"
        ) as archive, tarfile.open(
            fileobj=compressed, mode="w|", format=tarfile.GNU_FORMAT
        ) as output:
            for entry in archive:
                verify_path(entry.name)
                if entry.islnk():
                    verify_path(entry.linkname)
                if not (entry.isfile() or entry.isdir() or entry.issym() or entry.islnk()):
                    raise ValueError("Unsupported rootfs entry type")
                if set(entry.pax_headers) - PORTABLE_FIELDS:
                    raise ValueError("Cannot preserve extended metadata in GNU tar")
                if entry.isfile():
                    with archive.extractfile(entry) as data:
                        output.addfile(entry, data)
                else:
                    output.addfile(entry)
        with staging.open("rb") as stream:
            checksum = hashlib.file_digest(stream, "sha256").hexdigest()
        size = staging.stat().st_size
        os.link(staging, destination)
        return {"sha256": checksum, "bytes": size}
    finally:
        staging.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    try:
        print(json.dumps(pack(sys.stdin.buffer, args.destination)))
    except (OSError, ValueError, tarfile.TarError) as error:
        parser.exit(1, f"Could not prepare rootfs: {error}\n")


if __name__ == "__main__":
    main()
