# Implementation roadmap

## Device-independent work
- Android TV Compose frontend, D-pad focus, rooms, scenes, lights, climate, cameras and launcher integration contract.
- Home Assistant REST/WebSocket client, authentication, reconnect, entity registry and capability rendering.
- Rust OCI registry client, digest verification, safe layer extraction, persistent volumes, staged updates and rollback.
- Process supervisor, logs, health checks, dependency graph and execution backend interface.
- Docker API compatibility contract: version, info, images, containers, events, networks and volumes. Unsupported operations must fail explicitly; never report false privileges or isolation.
- D-Bus, OS Agent and Android network adapter contracts; test against upstream Supervisor requirements.
- Optional service catalog, backup/restore and CI builds with unit and integration tests.

## Hardware gates
- Verify Android ABI, executable policy, ptrace/PRoot, KVM, memory and background service lifetime using an actual APK, not only ADB shell.
- Validate upstream Core boot and persistence; then Supervisor and individual extensions.
- Investigate integrated IEEE 802.15.4 radio access and concurrent Thread/Zigbee before external coordinators. No automatic firmware changes.
- Validate launcher integration against existing launcher source and Android permissions.

## Acceptance
One APK; no root; no mandatory external coordinator; no secrets in repository; verified downloads; explicit unsupported capabilities; reproducible CI APK; physical device smoke tests before stable release.

Status: roadmap only; implementation and build verification pending.
