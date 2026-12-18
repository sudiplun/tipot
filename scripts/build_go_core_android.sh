#!/usr/bin/env bash
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_HOME
if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  ANDROID_NDK_HOME="$(ls -d "$ANDROID_HOME"/ndk/* 2>/dev/null | sort -V | tail -1)"
  export ANDROID_NDK_HOME
fi

command -v gomobile >/dev/null 2>&1 || go install golang.org/x/mobile/cmd/gomobile@latest
gomobile init

mkdir -p androidApp/libs
(cd go-core && gomobile bind -target=android/arm64,android/arm,android/amd64 -androidapi 31 -javapkg=com.sudiplun.tipot -o ../androidApp/libs/tipotcore.aar ./mobile)
rm -f androidApp/libs/tipotcore-sources.jar
