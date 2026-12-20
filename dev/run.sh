#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
mkdir -p "$ROOT/.cache/gradle" "$ROOT/.cache/android"
exec docker run --rm --user "$(id -u):$(id -g)" \
    -e HOME=/cache -e GRADLE_USER_HOME=/cache/gradle -e ANDROID_USER_HOME=/cache/android \
    -v "$ROOT/.cache":/cache -v "$ROOT":/work -w /work candlr-android-build "$@"
