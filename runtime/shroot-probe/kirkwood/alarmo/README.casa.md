# Alarmo (bundled)

Upstream: https://github.com/nielsfaber/alarmo, version 1.10.20, commit 183f4e9b8f3e1d8a99b66ad641de28bce86fb645.
Apache License 2.0 (see LICENSE). Only the files Home Assistant loads at runtime are copied:
Python modules, manifest.json, services.yaml, icons.json, translations/ and frontend/dist/.
No local changes. Casa Server installs this folder as custom_components/alarmo (AlarmoInstall.java)
unless that folder already exists without Casa's marker, in which case the user's copy is left alone.

To update: copy the same files from a new upstream release, update the version and commit above,
and bump Casa Server's versionCode.
