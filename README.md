# Home Assistant TV

Experimental native Android TV frontend and rootless Home Assistant runtime for Google TV Streamer. Home Assistant upstream remains the source of truth.

## Goals
- Apple Home-inspired remote-friendly UI, rooms, scenes, cameras and launcher integration.
- Connect to existing Home Assistant servers independently of local runtime.
- Unattended local installation where supported, Rust process management, verified artifacts and rollback.
- Preserve upstream Core, HACS and, only if validated, Supervisor and add-ons.
- No root, firmware modifications or WAN exposure by default.

## Status
Initial repository; no APK or device compatibility verified. PRoot, KVM, USB, Thread and Supervisor require physical validation. PRoot is not a security boundary.
