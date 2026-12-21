#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
./gradlew :app:assembleFossDebug :app:assembleStandardDebug :app:assembleFossDebugAndroidTest \
    :baselineprofile:assembleBenchmark :app:compileFossBenchmarkKotlin \
    :core:testDebugUnitTest :feature:testDebugUnitTest :app:testFossDebugUnitTest \
    :app:testStandardDebugUnitTest detekt ktlintCheck stabilityCheck --warning-mode all
python3 verify-tests.py
python3 verify-snapshots.py
python3 -m unittest discover -s ../stress-tests -p 'test_*.py'
python3 verify-package.py
python3 verify-runners.py
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
for flavor in foss standard; do
    apk="app/build/outputs/apk/$flavor/debug/app-$flavor-debug.apk"
    "$tools/apksigner" verify --verbose "$apk"
    "$tools/zipalign" -c -P 16 4 "$apk"
done
