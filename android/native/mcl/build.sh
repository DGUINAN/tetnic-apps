#!/bin/bash
# Build libmcljava.so for the phone ABIs from unmodified mcl 9f49ba06. Usage: MCL_DIR=/path/to/mcl ./build.sh
set -euo pipefail
cd "$(dirname "$0")"
MCL_DIR=${MCL_DIR:?set MCL_DIR to an mcl checkout at 9f49ba06}
test "$(git -C "$MCL_DIR" rev-parse --short=8 HEAD)" = 9f49ba06 || { echo "mcl is not at 9f49ba06"; exit 1; }
test -z "$(git -C "$MCL_DIR" status --porcelain --untracked-files=no)" || { echo "mcl tree is modified"; exit 1; }
NDK=${NDK:-$HOME/Android/Sdk/ndk/30.0.16248370}
"$NDK/ndk-build" -j"$(nproc)" MCL_DIR="$MCL_DIR" NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=jni/Android.mk NDK_APPLICATION_MK=jni/Application.mk
for a in libs/*/libmcljava.so; do sha256sum "$a"; done | tee SHA256SUMS
