#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ "$#" -ne 2 ]; then
    printf 'Usage: %s HA_VERSION MATTER_JS_VERSION\n' "$0" >&2
    exit 2
fi
lock_image() {
    image="$1"
    version="$2"
    case "$version" in
        ''|*[!0-9.]*)
            printf 'Provide a numeric release tag for %s\n' "$image" >&2
            return 2
            ;;
    esac
    docker pull "$image:$version" >&2
    reference=$(docker image inspect --format '{{index .RepoDigests 0}}' "$image:$version")
    case "$reference" in
        "$image"@sha256:*) printf '%s\n' "$reference" ;;
        *) printf 'Unexpected digest reference for %s\n' "$image" >&2; return 1 ;;
    esac
}
ha=$(lock_image ghcr.io/home-assistant/home-assistant "$1")
matter=$(lock_image ghcr.io/matter-js/matterjs-server "$2")
if ! (set -C; printf 'HA_IMAGE=%s\nMATTER_IMAGE=%s\n' "$ha" "$matter" > .env); then
    printf 'Preserving the existing .env. Move it before replacing the image lock.\n' >&2
    exit 1
fi
