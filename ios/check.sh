#!/bin/bash
# Compiles the iPhone app on Linux (no Mac needed) and shows what is missing. One at a time, few cores: other work runs on this machine.
#   ./check.sh            all errors, counted per file
#   ./check.sh keys/      the errors of the files whose path contains keys/
cd "$(dirname "$0")" || exit 1; L=$(mktemp)
flock /tmp/tetnic-ios-check.lock timeout 900 nice -n 15 ./gradlew -Dorg.gradle.java.home="${JAVA21:-/usr/lib/jvm/java-21-openjdk-amd64}" --max-workers=2 :shared:compileKotlinIosArm64 --console=plain > "$L" 2>&1
echo "errors: $(grep -c '^e: ' "$L")"
if [ -n "$1" ]; then grep '^e: ' "$L" | grep -F "$1" | sed 's#.*/\(android-sources/io/vogsphere/tetnic/wallet\|iosMain/kotlin\)/##' | cut -c1-240
else grep '^e: ' "$L" | sed 's#.*/\(android-sources/io/vogsphere/tetnic/wallet\|iosMain/kotlin\)/##; s#:.*##' | sort | uniq -c | sort -rn; fi
grep -E '^BUILD' "$L"; rm -f "$L"
