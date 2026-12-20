# Third-party licenses and source

Casa is an independent, unofficial project for Home Assistant.
The [EUPL-1.2](LICENSE) covers the original Casa source code. Upstream
components retain their own licenses and copyright notices.

## Casa Server runtime

| Component | License and provenance |
| --- | --- |
| Home Assistant Core | Apache-2.0. [Upstream source and license](https://github.com/home-assistant/core). |
| Shroot 1.2.0 | GNU GPL v3. [Upstream source and license](https://github.com/mekhontsev/shroot/tree/v1.2.0). See the [Casa Server build notes](runtime/shroot-probe/kirkwood/README.md) and adjacent patches for the runtime adaptations. |
| Matter Server | Apache-2.0. [Server source](https://github.com/matter-js/matterjs-server) and [Matter.js SDK](https://github.com/matter-js/matter.js). |
| Cloudflare Tunnel connector | Apache-2.0. [cloudflared source and license](https://github.com/cloudflare/cloudflared). |
| Alarmo 1.10.20 | Apache-2.0. [Upstream source](https://github.com/nielsfaber/alarmo), bundled unchanged with its LICENSE in `runtime/shroot-probe/kirkwood/alarmo`. |
| Node.js | [Project license and bundled dependency notices](https://github.com/nodejs/node/blob/main/LICENSE). |
| Debian glibc compatibility libraries | [Debian source and package copyright notices](https://packages.debian.org/bullseye/libc6). |

The runtime images contain additional operating-system packages and
language dependencies. This list covers the principal components.
Keep their original license files with the corresponding artifacts.
For redistribution, provide the corresponding source for the Shroot
binaries, including the exact modifications and build scripts used.

## Launcher integration

The Clean Your TV launcher code retains its [MIT license](docs/clean-your-tv-LICENSE.txt).


## Integration dependencies

Casa Server includes [MiniRacer 0.14.1](https://github.com/bpcreech/PyMiniRacer/tree/v0.14.1)
(ISC) and the ARM64 Alpine packages
[gcompat](https://pkgs.alpinelinux.org/package/v3.23/main/aarch64/gcompat) (NCSA),
[libucontext](https://pkgs.alpinelinux.org/package/v3.23/main/aarch64/libucontext) (ISC)
and [musl-obstack](https://pkgs.alpinelinux.org/package/v3.23/main/aarch64/musl-obstack)
(GPL-2.0-or-later). Corresponding upstream source archives for those Alpine
libraries are in the bundled integration asset. Each integration wheel carries
its upstream distribution metadata and any included license files. The
[wheel manifest](runtime/shroot-probe/kirkwood/community-wheels.sha256) identifies
the package versions and hashes. The local dictor wheel is built from the
[dictor 0.1.12 PyPI source distribution](https://pypi.org/project/dictor/0.1.12/#files).


## Casa Server notifications

[ntfy 2.38.4](https://github.com/binwiederhier/ntfy/releases/tag/v2.38.4), distributed under Apache License 2.0. The official Linux ARM64 executable is unmodified. Its license is packaged in assets/ntfy-LICENSE. Hogar uses the [Firebase Android messaging SDK](https://github.com/firebase/firebase-android-sdk), Apache License 2.0.
