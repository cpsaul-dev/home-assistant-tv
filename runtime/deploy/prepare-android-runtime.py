#!/usr/bin/env python3
"""Stage the pinned Android runtime and an optional offline Home Assistant image."""
import argparse
import gzip
import hashlib
from pathlib import Path
import re
import shutil
import stat
import subprocess
import tarfile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

SHIZUKU_SHA256 = "6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f"
IMAGE_SHA256 = "6759935626e9d14a54f12099a520faf4b82252b29dc369d99d9576f0e4c46f6e"
MATTER_SHA256 = "7a9aadd060a008aa522ab65f57f407ed56d00e4aa301a341cf3f485ea52005d4"
CORE_REGISTRY_MANIFEST = "sha256:4003b64579a9a0a585f141ae49a4213d92fa808af47813c8ea7f40bffeba824f"
CORE_BASE_MANIFEST = "sha256:1e012167d650898aed39e087eeeee982cb1a40122286400e5e11b54ece702a12"
OCI_LOCALE_SHA256 = "1257597210f43630e7c8a745ae95127e96b93a43515ac5163cab459ddc1664b3"
HELPERS = (
    "bin/shroot",
    "libexec/shroot/runtime.json",
    *(f"libexec/shroot/libshroot_guest_{name}.so"
      for name in ("bootstrap", "image", "run", "service", "supervisor")),
)


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def stage_matter(output, image, compiler):
    source = Path(__file__).with_name("matter-android-interface.c")
    for target, name in (
        ("armv7a-linux-androideabi30", "matter-ifindex-arm"),
        ("aarch64-linux-android30", "matter-ifindex-arm64"),
        ("aarch64-linux-gnu", "matter-interface-map.so"),
    ):
        flags = ["-fuse-ld=lld", "-shared", "-fPIC", "-nostdlib"] if target.endswith("-gnu") else []
        subprocess.run(
            [str(compiler), f"--target={target}", "-O2", "-Wall", "-Wextra", "-Werror",
             *flags, str(source), "-o", str(output / name)],
            check=True,
        )
    shutil.copyfile(Path(__file__).with_name("streamer-matter.sh"), output / "streamer-matter.sh")
    shutil.copyfile(image, output / "matter.hrimage")


def stage_notices(output, shroot, glibc, manifest, mode, matter_image):
    notices = output / "notices"
    notices.mkdir()
    shroot_docs = shroot / "share/doc/shroot"
    if (shroot_docs / "LICENSE").is_file():
        shutil.copyfile(shroot_docs / "LICENSE", notices / "Shroot-GPL-3.0.txt")
    dependency_notices = sorted((shroot_docs / "licenses").glob("*.txt"))
    if dependency_notices:
        dependencies = notices / "shroot-dependencies"
        dependencies.mkdir()
        for path in dependency_notices:
            shutil.copyfile(path, dependencies / path.name)

    libc_docs = glibc.resolve().parent.parent / "share/doc/libc6"
    libc_version = "see the source package used to prepare the libc files"
    if (libc_docs / "copyright").is_file():
        shutil.copyfile(libc_docs / "copyright", notices / "glibc-copyright.txt")
    if (libc_docs / "changelog.Debian.gz").is_file():
        with gzip.open(libc_docs / "changelog.Debian.gz", "rt", encoding="utf-8") as changelog:
            first = changelog.readline()
        if match := re.match(r"glibc \(([^)]+)\)", first):
            libc_version = match[1]

    if matter_image:
        with tarfile.open(matter_image, "r:gz") as rootfs:
            for name in ("Apache-2.0", "LGPL-2.1"):
                with rootfs.extractfile(f"usr/share/common-licenses/{name}") as source:
                    with (notices / f"{name}.txt").open("wb") as target:
                        shutil.copyfileobj(source, target)

    (notices / "THIRD_PARTY.txt").write_text(
        "Casa · Server — bundled components and upstream sources\n\n"
        "Shroot 1.2.0 · GPL-3.0\n"
        "https://github.com/mekhontsev/shroot/tree/v1.2.0\n"
        "Casa changes the ELF interpreter path in the image helper when packing the runtime.\n\n"
        f"GNU C Library · {libc_version} · see glibc-copyright.txt\n"
        "https://sources.debian.org/src/glibc/\n\n"
        "Shizuku 13.6.0 · Apache-2.0\n"
        "https://github.com/RikkaApps/Shizuku/tree/v13.6.0\n\n"
        f"Home Assistant Core · {mode} · ARM64 manifest {manifest} · Apache-2.0\n"
        "https://github.com/home-assistant/core\n\n"
        + ("Matter.js Server 1.6.1 · Apache-2.0\n"
           "https://github.com/matter-js/matterjs-server/tree/v1.6.1\n"
           "The GNU rootfs retains the distribution package notices under /usr/share/doc.\n"
           if matter_image else ""),
        encoding="utf-8",
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--shroot", type=Path, required=True, help="Shroot 1.2.0 ARM64 release directory")
    parser.add_argument("--glibc", type=Path, required=True, help="ARM64 glibc library directory")
    parser.add_argument("--shizuku-apk", type=Path, required=True, help="Official Shizuku 13.6.0 APK")
    parser.add_argument("--output", type=Path, required=True)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--image", type=Path, help="Include the pinned rootfs for offline installation")
    source.add_argument("--image-url", help="HTTPS endpoint serving the pinned rootfs")
    source.add_argument("--official-registry", action="store_true",
                        help="Download the pinned ARM64 image directly from Home Assistant's GHCR")
    parser.add_argument("--image-sha256", help="Verified SHA-256 for a new offline GNU rootfs")
    parser.add_argument("--core-oci-manifest", help="Verified ARM64 OCI manifest digest for the rootfs or registry")
    parser.add_argument("--matter-image", type=Path, help="Pinned Matter.js ARM64 GNU rootfs")
    parser.add_argument("--matter-clang", "--ndk-clang", dest="ndk_clang", type=Path,
                        help="Android NDK LLVM clang executable")
    parser.add_argument("--oci-locale-file", type=Path, help="Verified glibc C.utf8/LC_CTYPE file")
    args = parser.parse_args()
    if args.matter_image and not args.ndk_clang:
        parser.error("--matter-image requires --ndk-clang")
    if args.official_registry:
        if not args.ndk_clang or not args.oci_locale_file:
            parser.error("--official-registry requires --oci-locale-file and --ndk-clang")
        if sha256_file(args.oci_locale_file) != OCI_LOCALE_SHA256:
            parser.error("glibc C.utf8 locale checksum mismatch")
        if args.core_oci_manifest and not re.fullmatch(r"sha256:[0-9a-f]{64}", args.core_oci_manifest):
            parser.error("Invalid registry manifest digest")
    elif args.oci_locale_file:
        parser.error("--oci-locale-file requires --official-registry")
    if args.matter_image and sha256_file(args.matter_image) != MATTER_SHA256:
        parser.error("Matter image checksum mismatch")
    if args.image_url and not args.image_url.startswith("https://"):
        parser.error("--image-url must use HTTPS")
    if args.image_sha256 is not None or (args.core_oci_manifest is not None and not args.official_registry):
        if (not args.image or not re.fullmatch(r"[0-9a-f]{64}", args.image_sha256 or "")
                or not re.fullmatch(r"sha256:[0-9a-f]{64}", args.core_oci_manifest or "")):
            parser.error("--image-sha256 and --core-oci-manifest require --image and verified digests")
    if args.image and sha256_file(args.image) != (args.image_sha256 or IMAGE_SHA256):
        parser.error("Home Assistant image checksum mismatch")
    if sha256_file(args.shizuku_apk) != SHIZUKU_SHA256:
        parser.error("Official Shizuku APK checksum mismatch")

    # Stage into a new directory so an earlier offline image can never leak into a remote build.
    args.output.mkdir(parents=True, exist_ok=False)
    shutil.copyfile(args.shizuku_apk, args.output / "shizuku.apk")
    with ZipFile(args.output / "runtime.hrpack", "w") as archive:
        files = [(name, args.shroot / name) for name in HELPERS]
        files += [(name, args.glibc / source) for name, source in (
            ("ld", "ld-linux-aarch64.so.1"), ("libm.so.6", "libm.so.6"), ("libc.so.6", "libc.so.6"))]
        for name, path in files:
            if not stat.S_ISREG(path.stat().st_mode):
                parser.error(f"Runtime entry must be a regular file: {name}")
            data = path.read_bytes()
            if name.endswith("_image.so"):
                new_loader = b"/data/local/tmp/hr03/ld\0"
                candidates = (b"/lib/ld-linux-aarch64.so.1\0", b"/data/local/tmp/hrsl/ld\0")
                old_loaders = [loader for loader in candidates if data.count(loader) == 1]
                if len(old_loaders) != 1:
                    parser.error("Unexpected Shroot image helper interpreter")
                old_loader = old_loaders[0]
                data = data.replace(old_loader, new_loader.ljust(len(old_loader), b"\0"))
            item = ZipInfo(name)
            item.compress_type = ZIP_DEFLATED
            archive.writestr(item, data)
    if args.image:
        shutil.copyfile(args.image, args.output / "home-assistant.hrimage")
        if args.image_sha256:
            (args.output / "home-assistant-image.properties").write_text(
                f"size={args.image.stat().st_size}\n"
                f"sha256={args.image_sha256}\n"
                f"manifest={args.core_oci_manifest}\n"
            )
    elif args.image_url:
        (args.output / "home-assistant-url.txt").write_text(args.image_url + "\n")
    else:
        manifest = args.core_oci_manifest or CORE_REGISTRY_MANIFEST
        (args.output / "home-assistant-official-oci.txt").write_text(manifest + "\n")
        shutil.copyfile(args.oci_locale_file, args.output / "oci-lc-ctype")
        subprocess.run(
            [str(args.ndk_clang), "--target=aarch64-linux-gnu", "-fuse-ld=lld",
             "-shared", "-fPIC", "-nostdlib", "-Wall", "-Wextra", "-Werror",
             str(Path(__file__).with_name("shroot-utf8.c")), "-o", str(args.output / "oci-utf8.so")],
            check=True,
        )
    if args.matter_image:
        stage_matter(args.output, args.matter_image, args.ndk_clang)
    if args.official_registry:
        mode = "downloaded from GitHub Container Registry"
    elif args.image:
        mode = "root filesystem included in the APK"
    else:
        mode = "downloaded from an HTTPS endpoint"
    stage_notices(
        args.output, args.shroot, args.glibc,
        args.core_oci_manifest or (CORE_REGISTRY_MANIFEST if args.official_registry else CORE_BASE_MANIFEST),
        mode, args.matter_image,
    )


if __name__ == "__main__":
    main()
