#!/bin/sh
# Starts a headless emulator in a container of its own, with its own adb server,
# so devices attached to the host are never touched.
#   dev/emulator.sh                            start and wait for boot
#   docker exec candlr-emulator adb ...        drive it
#   docker rm -f candlr-emulator               stop it
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
docker run -d --name candlr-emulator --device /dev/kvm --group-add "$(stat -c %g /dev/kvm)" \
    --user "$(id -u):$(id -g)" -e HOME=/cache -e ANDROID_USER_HOME=/cache/android -e ANDROID_AVD_HOME=/cache/avd \
    -v "$ROOT/.cache":/cache -v "$ROOT":/work -w /work candlr-android-build sh -c '
        mkdir -p /cache/avd
        # Left behind when the container is removed while running.
        rm -rf /cache/avd/test.avd/*.lock
        [ -d /cache/avd/test.avd ] || echo no | avdmanager create avd -n test -d pixel_7 -k "system-images;android-36;google_apis;x86_64" >/dev/null
        exec "$ANDROID_HOME"/emulator/emulator -avd test -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect' >/dev/null
docker exec candlr-emulator sh -c 'timeout 300 adb wait-for-device && for i in $(seq 150); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" = 1 ] && adb shell pm path android >/dev/null && exit 0; sleep 2; done; exit 1' \
    || { echo "The emulator did not boot; see: docker logs candlr-emulator" >&2; exit 1; }
