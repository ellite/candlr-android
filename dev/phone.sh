#!/bin/sh
# Installs the debug build on a phone with wireless debugging on, keeping its data.
# Needs an adb home already paired with the phone: ADB_KEYS=/path dev/phone.sh <ip>
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
IP=${1:?usage: dev/phone.sh <ip>}
# The debugging port is random.
PORTS=$(python3 -I - "$IP" <<'PY'
import concurrent.futures, socket, sys
def probe(port):
    with socket.socket() as s:
        s.settimeout(1.5)
        return port if s.connect_ex((sys.argv[1], port)) == 0 else None
with concurrent.futures.ThreadPoolExecutor(200) as pool:
    print(*[p for p in pool.map(probe, range(30000, 50000)) if p])
PY
)
exec docker run --rm --user "$(id -u):$(id -g)" -e HOME=/cache -e ANDROID_USER_HOME=/cache/android \
    -v "$ROOT/.cache":/cache -v "${ADB_KEYS:?set ADB_KEYS to a paired adb home}":/cache/.android -v "$ROOT":/work candlr-android-build sh -c '
    IP=$1; shift
    adb start-server >/dev/null 2>&1
    S=
    # A first attempt can fail, so go round more than once.
    for attempt in 1 2 3; do
        for port in "$@"; do
            timeout 20 adb connect "$IP:$port" >/dev/null 2>&1; sleep 3
            if adb devices | grep -q "^$IP:$port[[:space:]]*device$"; then S="$IP:$port"; break 2; fi
            adb disconnect "$IP:$port" >/dev/null 2>&1
        done
    done
    [ -n "$S" ] || { echo "No connection. Is wireless debugging on and the phone paired?" >&2; exit 1; }
    echo "Connected to $(adb -s "$S" shell getprop ro.product.model)"
    adb -s "$S" logcat -c
    adb -s "$S" install -r /work/app/build/outputs/apk/debug/app-debug.apk || exit 1
    adb -s "$S" shell am force-stop com.candlr.android
    adb -s "$S" shell am start -n com.candlr.android/.MainActivity >/dev/null
    sleep 6
    echo "Running as pid $(adb -s "$S" shell pidof com.candlr.android)"
    adb -s "$S" logcat -d -b crash | grep -A8 candlr | head -20
    adb disconnect >/dev/null
' _ "$IP" $PORTS
