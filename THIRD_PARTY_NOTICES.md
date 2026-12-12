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
| Node.js | [Project license and bundled dependency notices](https://github.com/nodejs/node/blob/main/LICENSE). |
| Debian glibc compatibility libraries | [Debian source and package copyright notices](https://packages.debian.org/bullseye/libc6). |

The runtime images contain additional operating-system packages and
language dependencies. This list covers the principal components.
Keep their original license files with the corresponding artifacts.
For redistribution, provide the corresponding source for the Shroot
binaries, including the exact modifications and build scripts used.

## Launcher integration

The Clean Your TV launcher code retains its [MIT license](docs/clean-your-tv-LICENSE.txt).
