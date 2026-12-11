#!/system/bin/sh
# Run on the Streamer. The directory argument contains the two builds of
# matter-android-interface.c, named ifindex and interface-map.so.
set -eu

if [ "$#" -ne 3 ]; then
    printf 'Usage: %s <shroot-runtime> <matter-library> <interface-tools>\n' "$0" >&2
    exit 2
fi

runtime=$1
library=$2
tools=$3
for directory in "$runtime" "$library" "$tools"; do
    case "$directory" in
        /*) ;;
        *) printf 'Use absolute paths.\n' >&2; exit 2 ;;
    esac
done

interfaces=$("$tools/ifindex")
test -n "$interfaces"
port=${HR_MATTER_PORT:-15581}
case "$port" in
    *[!0-9]*|'') exit 2 ;;
esac
test "$port" -ge 1024
test "$port" -le 65535
primary=$(ip -o route show default 2>/dev/null | awk '{for (i=1; i<NF; i++) if ($i=="dev") {print $(i+1); exit}}')
if [ -z "$primary" ]; then
    primary=$(ip -6 -o route show default 2>/dev/null | awk '{for (i=1; i<NF; i++) if ($i=="dev") {print $(i+1); exit}}')
fi
test -n "$primary"
export SHROOT_LIBRARY="$library" LD_LIBRARY_PATH="$runtime"
cd "$runtime"

exec "$runtime/bin/shroot" exec matter-gnu --user 0:0 --network host --cwd /app \
    --bind-ro-create "$tools/interface-map.so" /tmp/home-runtime-matter-interface.so \
    --env PATH=/usr/local/bin:/usr/local/sbin:/usr/sbin:/usr/bin:/sbin:/bin \
    --env "HR_INTERFACE_MAP=$interfaces" \
    --env LD_PRELOAD=/tmp/home-runtime-matter-interface.so \
    -- /usr/local/bin/node --enable-source-maps /app/node_modules/matter-server/dist/esm/MatterServer.js \
    --listen-address 127.0.0.1 --port "$port" --primary-interface "$primary" --storage-path /data
