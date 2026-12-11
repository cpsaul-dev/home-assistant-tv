#!/usr/bin/env python3
"""Save or restore a stopped Home Assistant configuration into a new directory."""

import argparse
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import tarfile
import tempfile


ARCHIVE = "config.tar.gz"
MANIFEST = "checkpoint.json"
LOCK = ".ha_run.lock"


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def validate_image(image):
    if not re.fullmatch(r"sha256:[0-9a-f]{64}", image):
        raise ValueError("Invalid Core image digest")


def verify(checkpoint):
    document = json.loads((checkpoint / MANIFEST).read_text())
    if document["format"] != 1:
        raise ValueError("Unsupported checkpoint format")
    validate_image(document["core_image"])
    if sha256(checkpoint / ARCHIVE) != document["config_sha256"]:
        raise ValueError("Configuration archive checksum mismatch")
    return document["core_image"]


def safe_config_member(member, destination):
    if not (member.isdir() or member.isfile()):
        raise ValueError("Configuration contains an unsupported file type")
    return tarfile.data_filter(member, destination)


def create(config, destination, image):
    validate_image(image)
    if config.is_symlink() or not (config / "configuration.yaml").is_file():
        raise ValueError("Expected a Home Assistant configuration directory")
    if destination.exists() or destination.is_symlink() or destination.resolve().is_relative_to(config.resolve()):
        raise ValueError("Choose a new checkpoint directory outside the configuration")
    descriptor = os.open(config / LOCK, os.O_CREAT | os.O_RDWR | os.O_NOFOLLOW, 0o600)
    with os.fdopen(descriptor, "rb") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        write_checkpoint(config, destination, image)


def write_checkpoint(config, destination, image):
    with tempfile.TemporaryDirectory(prefix=".checkpoint-", dir=destination.parent) as staging:
        pending = Path(staging) / "checkpoint"
        pending.mkdir(mode=0o700)

        def validate_member(member):
            if member.name == "./" + LOCK:
                return None
            safe_config_member(member, staging)
            return member

        with tarfile.open(pending / ARCHIVE, "w:gz", compresslevel=3) as archive:
            archive.add(config, arcname=".", filter=validate_member)
        document = {"format": 1, "core_image": image, "config_sha256": sha256(pending / ARCHIVE)}
        (pending / MANIFEST).write_text(json.dumps(document) + "\n")
        verify(pending)
        pending.rename(destination)


def restore(checkpoint, destination):
    image = verify(checkpoint)
    if destination.exists() or destination.is_symlink():
        raise ValueError("Choose a new restore directory")
    with tempfile.TemporaryDirectory(prefix=".restore-", dir=destination.parent) as staging:
        pending = Path(staging) / "config"
        pending.mkdir(mode=0o700)
        with tarfile.open(checkpoint / ARCHIVE, "r:gz") as archive:
            archive.extractall(pending, filter=safe_config_member)
        if not (pending / "configuration.yaml").is_file():
            raise ValueError("Checkpoint is missing configuration.yaml")
        pending.rename(destination)
    return image


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    save = commands.add_parser("create", help="Create a checkpoint after stopping Core")
    save.add_argument("config", type=Path)
    save.add_argument("destination", type=Path)
    save.add_argument("image")
    check = commands.add_parser("verify")
    check.add_argument("checkpoint", type=Path)
    recover = commands.add_parser("restore")
    recover.add_argument("checkpoint", type=Path)
    recover.add_argument("destination", type=Path)
    args = parser.parse_args()
    try:
        if args.command == "create":
            os.umask(0o077)
            create(args.config, args.destination, args.image)
        elif args.command == "verify":
            print(verify(args.checkpoint))
        else:
            os.umask(0o077)
            print(restore(args.checkpoint, args.destination))
    except (OSError, ValueError, KeyError, TypeError, tarfile.TarError) as error:
        parser.exit(1, f"Checkpoint failed: {error}\n")


if __name__ == "__main__":
    main()
