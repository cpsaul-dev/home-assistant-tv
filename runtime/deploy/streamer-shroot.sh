#!/usr/bin/env bash
# Inspect the Home Runtime instance managed by the server APK.
set -euo pipefail

target=""
while read -r candidate state _; do
    [[ "$state" == device ]] || continue
    model=$(adb -s "$candidate" shell -n getprop ro.product.device | tr -d '\r')
    case "$model" in
        kirkwood)
            [[ -z "$target" ]] || { echo "More than one Streamer is available." >&2; exit 2; }
            target="$candidate"
            ;;
    esac
done < <(adb devices | tail -n +2)
[[ -n "$target" ]] || { echo "No Google TV Streamer is authorized in ADB." >&2; exit 2; }
remote_port=${2:-18127}
if ! [[ "$remote_port" =~ ^[0-9]{4,5}$ ]] || (( 10#$remote_port < 1024 || 10#$remote_port > 65535 )); then
    echo "Choose a port between 1024 and 65535." >&2
    exit 2
fi

case "${1:-}" in
    status)
        adb -s "$target" shell -T /system/bin/sh -s "$remote_port" <<'ADB'
response=$(printf 'GET / HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n' |
    timeout 4 toybox nc -w 2 127.0.0.1 "$1" 2>/dev/null | grep -iE '^HTTP/|^Location:')
printf '%s\n' "$response"
case "$response" in HTTP/*) exit 0;; *) exit 1;; esac
ADB
        ;;
    verify)
        port=$(adb -s "$target" forward tcp:0 "tcp:$remote_port")
        trap 'adb -s "$target" forward --remove tcp:"$port" >/dev/null' EXIT
        origin="http://127.0.0.1:$port"
        adb -s "$target" shell 'test -f /data/local/tmp/hr03/.ready'
        status=$(curl --silent --show-error --max-time 10 --output /dev/null --write-out '%{http_code}' "$origin/")
        api=$(curl --silent --show-error --max-time 10 --output /dev/null --write-out '%{http_code}' "$origin/api/")
        printf 'Home Assistant: HTTP %s\nAPI antes de autenticar: HTTP %s\n' "$status" "$api"
        if [[ "$status" == 302 ]]; then
            onboarding=$(curl --silent --show-error --max-time 10 --output /dev/null --write-out '%{http_code}' "$origin/onboarding.html")
            printf 'Configuración inicial: HTTP %s\n' "$onboarding"
            [[ "$onboarding" == 200 && "$api" == 401 ]]
            exit $?
        fi
        [[ "$status" == 200 && "$api" == 401 ]]
        ;;
    forward)
        adb -s "$target" forward tcp:18125 "tcp:$remote_port"
        printf 'http://127.0.0.1:18125/\n'
        ;;
    *)
        echo "Usage: $0 status|verify|forward [server-port]" >&2
        exit 2
        ;;
esac
